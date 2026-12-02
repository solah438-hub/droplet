const TOKEN = /^[A-Za-z0-9_-]{43}$/;
const ROUTE = /^[a-f0-9]{32}$/;
const FRAME_HEADER = 17;
const FRAME_LIMIT = 32_768;
const CLIENT_LIMIT = 8;
const HTTP_IDLE_MS = 45_000;
const HTTP_POLL_MS = 8_000;
const HTTP_QUEUE_LIMIT = 512 * 1024;
const ENROLLMENT_LIFETIME = 72 * 60 * 60 * 1000;
const OPEN = 1, DATA = 2, CLOSE = 3;

function randomHex(bytes) {
  return Array.from(crypto.getRandomValues(new Uint8Array(bytes)), b => b.toString(16).padStart(2, "0")).join("");
}

function token() {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...bytes)).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

async function digest(value) {
  return new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value)));
}

function equal(left, right) {
  if (!left || !right || left.length !== right.length) return false;
  let difference = 0;
  for (let i = 0; i < left.length; i++) difference |= left[i] ^ right[i];
  return difference === 0;
}

function bearer(request) {
  const header = request.headers.get("Authorization") || "";
  const value = header.startsWith("Bearer ") ? header.slice(7) : "";
  return TOKEN.test(value) ? value : "";
}

function response(body, status = 200) {
  return Response.json(body, { status, headers: { "Cache-Control": "no-store" } });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/health" && request.method === "GET") return response({ service: "droplet-relay", version: 1 });
    const credential = bearer(request);

    // Provisioning is an operator action. Public clients cannot allocate rooms.
    const revoke = url.pathname.match(/^\/v1\/provision\/([a-f0-9]{32})$/);
    const issue = url.pathname === "/v1/enrollments" && request.method === "POST";
    if (issue || (url.pathname === "/v1/provision" && request.method === "POST") || (revoke && request.method === "DELETE")) {
      if (!credential || !TOKEN.test(env.PROVISION_TOKEN || "") ||
          !equal(await digest(credential), await digest(env.PROVISION_TOKEN))) return response({ error: "Unauthorized" }, 401);
      if (revoke) return env.ROOMS.getByName(revoke[1]).fetch("https://internal/provision", { method: "DELETE" });
      if (issue) {
        const route = randomHex(16), code = token();
        const result = await env.ROOMS.getByName(route).fetch("https://internal/enrollment/issue", {
          method: "POST", headers: { Authorization: "Bearer " + code }
        });
        if (!result.ok) return response({ error: "Could not issue setup code" }, 503);
        return response({ code: route + "." + code, expiresAt: (await result.json()).expiresAt }, 201);
      }
      const route = randomHex(16), host = token(), phone = token();
      const room = env.ROOMS.getByName(route);
      const result = await room.fetch("https://internal/provision", {
        method: "POST", body: JSON.stringify({ host, phone })
      });
      if (!result.ok) return response({ error: "Could not provision room" }, 503);
      return response({ route, host, phone }, 201);
    }

    const enrollment = url.pathname.match(/^\/v1\/enrollments\/([a-f0-9]{32})$/);
    if (enrollment && request.method === "POST") {
      if (!credential) return response({ error: "Unauthorized" }, 401);
      const result = await env.ROOMS.getByName(enrollment[1]).fetch("https://internal/enrollment/redeem", {
        method: "POST", headers: { Authorization: "Bearer " + credential }
      });
      if (!result.ok) return result;
      return response({ route: enrollment[1], ...await result.json() }, 201);
    }

    const http = url.pathname.match(/^\/v1\/rooms\/([a-f0-9]{32})\/http(?:\/([a-f0-9]{32}))?$/);
    if (http) {
      if (!credential) return response({ error: "Unauthorized" }, 401);
      if ((!http[2] && request.method !== "POST") ||
          (http[2] && !["GET", "POST", "DELETE"].includes(request.method))) {
        return response({ error: "Unknown route" }, 404);
      }
      return env.ROOMS.getByName(http[1]).fetch(request);
    }
    const match = url.pathname.match(/^\/v1\/rooms\/([a-f0-9]{32})\/(host|phone)$/);
    if (!match || request.method !== "GET") return response({ error: "Unknown route" }, 404);
    if (!credential) return response({ error: "Unauthorized" }, 401);
    if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") return response({ error: "WebSocket required" }, 426);
    return env.ROOMS.getByName(match[1]).fetch(request);
  }
};

// Hibernating sockets retain routing attachments while the object is idle.
export class RelayRoom {
  constructor(state) {
    this.state = state;
    // Open HTTP streams are ephemeral, just like a TCP socket. A fresh host or
    // object instance requires a fresh stream and a new pinned TLS handshake.
    this.httpStreams = new Map();
  }

  async fetch(request) {
    const path = new URL(request.url).pathname;
    if (path === "/provision" && request.method === "DELETE") {
      await this.state.storage.transaction(async transaction => {
        await transaction.delete("credentials");
        await transaction.delete("enrollment");
      });
      for (const socket of this.state.getWebSockets()) this.end(socket, 1008, "Room revoked");
      for (const id of this.httpStreams.keys()) this.closeHttp(id);
      return response({ revoked: true });
    }
    if (path === "/enrollment/issue" && request.method === "POST") {
      const proof = await digest(bearer(request));
      const expiresAt = Date.now() + ENROLLMENT_LIFETIME;
      return this.state.storage.transaction(async transaction => {
        if (await transaction.get("credentials") || await transaction.get("enrollment")) {
          return response({ error: "Room already allocated" }, 409);
        }
        await transaction.put("enrollment", { proof, expiresAt });
        return response({ expiresAt }, 201);
      });
    }
    if (path === "/enrollment/redeem" && request.method === "POST") {
      const proof = await digest(bearer(request));
      const host = token(), phone = token();
      const keys = { host: await digest(host), phone: await digest(phone) };
      return this.state.storage.transaction(async transaction => {
        const enrollment = await transaction.get("enrollment");
        if (!enrollment || enrollment.expiresAt <= Date.now() || !equal(enrollment.proof, proof)) {
          return response({ error: "Setup code is invalid, expired, or already used" }, 401);
        }
        await transaction.delete("enrollment");
        await transaction.put("credentials", keys);
        return response({ host, phone }, 201);
      });
    }
    if (path === "/provision" && request.method === "POST") {
      const { host, phone } = await request.json();
      if (!TOKEN.test(host) || !TOKEN.test(phone)) return response({ error: "Invalid credentials" }, 400);
      const keys = { host: await digest(host), phone: await digest(phone) };
      return this.state.storage.transaction(async transaction => {
        if (await transaction.get("credentials")) return response({ error: "Already provisioned" }, 409);
        await transaction.put("credentials", keys);
        return response({ ready: true }, 201);
      });
    }

    const http = path.match(/^\/v1\/rooms\/[a-f0-9]{32}\/http(?:\/([a-f0-9]{32}))?$/);
    const role = http ? "phone" : path.split("/").at(-1);
    if (role !== "host" && role !== "phone") return response({ error: "Unknown role" }, 404);
    const credential = bearer(request);
    const proof = credential ? await digest(credential) : null;
    const keys = await this.state.storage.get("credentials");
    if (!proof || !keys || !equal(keys[role], proof)) {
      return response({ error: "Unauthorized" }, 401);
    }

    this.expireHttp();
    const current = this.state.getWebSockets("host").find(socket => socket.readyState === 1);
    if (http) return this.httpRequest(request, http[1], current);
    if (role === "phone" && !current) return response({ error: "PC is offline" }, 503);
    if (role === "phone" && this.clientCount() >= CLIENT_LIMIT) {
      return response({ error: "PC is busy" }, 429);
    }

    const [client, server] = Object.values(new WebSocketPair());
    const id = randomHex(16);
    if (role === "host") {
      // Complete the old generation before accepting a replacement.
      for (const socket of this.state.getWebSockets()) this.end(socket, 1012, "PC session replaced");
      for (const oldId of this.httpStreams.keys()) this.closeHttp(oldId);
    }
    this.state.acceptWebSocket(server, [role, id]);
    server.serializeAttachment({ role, id, host: role === "phone" ? current.deserializeAttachment().id : id });
    if (role === "phone" && !this.send(current, frame(OPEN, id))) this.end(server, 1012, "PC disconnected");
    return new Response(null, { status: 101, webSocket: client });
  }

  clientCount() {
    return this.state.getWebSockets("phone").length + this.httpStreams.size;
  }

  async httpRequest(request, streamId, host) {
    if (!streamId) {
      if (!host) return response({ error: "PC is offline" }, 503);
      if (this.clientCount() >= CLIENT_LIMIT) return response({ error: "PC is busy" }, 429);
      const id = randomHex(16);
      const stream = { host: host.deserializeAttachment().id, touched: Date.now(), bytes: 0, queue: [] };
      this.httpStreams.set(id, stream);
      this.scheduleHttpExpiry();
      if (!this.send(host, frame(OPEN, id))) {
        this.closeHttp(id);
        return response({ error: "PC is offline" }, 503);
      }
      return response({ stream: id }, 201);
    }
    const stream = this.httpStreams.get(streamId);
    if (!stream || !host || host.deserializeAttachment().id !== stream.host) {
      return response({ error: "Relay stream closed" }, 410);
    }
    if (request.method === "DELETE") {
      this.closeHttp(streamId, true);
      return new Response(null, { status: 204 });
    }
    stream.touched = Date.now();
    if (request.method === "POST") {
      if (stream.finished) return response({ error: "Relay stream closed" }, 410);
      const size = Number(request.headers.get("Content-Length"));
      if (!Number.isSafeInteger(size) || size < 1 || size > FRAME_LIMIT) {
        this.closeHttp(streamId, true);
        return response({ error: "Invalid frame length" }, 400);
      }
      const bytes = new Uint8Array(await request.arrayBuffer());
      if (bytes.length !== size || this.httpStreams.get(streamId) !== stream || !this.send(host, frame(DATA, streamId, bytes))) {
        this.closeHttp(streamId, true);
        return response({ error: "Relay stream closed" }, 410);
      }
      return new Response(null, { status: 204 });
    }
    if (stream.poll) return response({ error: "A relay poll is already open" }, 409);
    if (!stream.queue.length && !stream.finished) {
      await new Promise(resolve => {
        const timer = setTimeout(resolve, HTTP_POLL_MS);
        stream.poll = () => { clearTimeout(timer); resolve(); };
      });
      stream.poll = null;
    }
    if (this.httpStreams.get(streamId) !== stream) return response({ error: "Relay stream closed" }, 410);
    const bytes = stream.queue.shift();
    if (!bytes) {
      if (stream.finished) {
        this.closeHttp(streamId);
        return response({ error: "Relay stream closed" }, 410);
      }
      return new Response(null, { status: 204, headers: { "Cache-Control": "no-store" } });
    }
    stream.bytes -= bytes.length;
    return new Response(bytes, { headers: { "Content-Type": "application/octet-stream", "Cache-Control": "no-store" } });
  }

  expireHttp() {
    const cutoff = Date.now() - HTTP_IDLE_MS;
    for (const [id, stream] of this.httpStreams) if (stream.touched <= cutoff) this.closeHttp(id, true);
  }

  scheduleHttpExpiry() {
    if (this.httpExpiry || !this.httpStreams.size) return;
    const oldest = Math.min(...Array.from(this.httpStreams.values(), stream => stream.touched));
    this.httpExpiry = setTimeout(() => {
      this.httpExpiry = null;
      this.expireHttp();
      this.scheduleHttpExpiry();
    }, Math.max(1, oldest + HTTP_IDLE_MS - Date.now()));
    this.httpExpiry?.unref?.();
  }

  closeHttp(id, notifyHost = false) {
    const stream = this.httpStreams.get(id);
    if (!stream) return;
    this.httpStreams.delete(id);
    if (!this.httpStreams.size && this.httpExpiry) {
      clearTimeout(this.httpExpiry);
      this.httpExpiry = null;
    }
    stream.poll?.();
    if (notifyHost) this.send(this.state.getWebSockets(stream.host)[0], frame(CLOSE, id));
  }

  webSocketMessage(socket, message) {
    const source = socket.deserializeAttachment();
    if (!source || !(message instanceof ArrayBuffer)) return this.end(socket, 1003, "Binary frames required");
    const bytes = new Uint8Array(message);
    if (source.role === "phone") {
      if (!bytes.length || bytes.length > FRAME_LIMIT) return this.end(socket, 1009, "Invalid frame size");
      const host = this.state.getWebSockets(source.host)[0];
      if (!this.send(host, frame(DATA, source.id, bytes))) this.end(socket, 1012, "PC disconnected");
      return;
    }
    if (bytes.length < FRAME_HEADER || bytes.length > FRAME_HEADER + FRAME_LIMIT ||
        (bytes[0] !== DATA && bytes[0] !== CLOSE) ||
        (bytes[0] === DATA && bytes.length === FRAME_HEADER) ||
        (bytes[0] === CLOSE && bytes.length !== FRAME_HEADER)) {
      return this.end(socket, 1002, "Invalid frame");
    }
    const id = Array.from(bytes.subarray(1, FRAME_HEADER), b => b.toString(16).padStart(2, "0")).join("");
    if (!ROUTE.test(id)) return;
    const phone = this.state.getWebSockets(id)[0];
    const http = this.httpStreams.get(id);
    if (http?.host === source.id) {
      const length = bytes.length - FRAME_HEADER;
      if (bytes[0] === CLOSE) {
        http.finished = true;
        http.poll?.();
      } else if (http.bytes + length > HTTP_QUEUE_LIMIT) {
        this.closeHttp(id, true);
      } else {
        http.queue.push(bytes.slice(FRAME_HEADER));
        http.bytes += length;
        http.poll?.();
      }
      return;
    }
    if (!phone || phone.deserializeAttachment()?.host !== source.id) return;
    if (bytes[0] === CLOSE) this.end(phone, 1000, "Stream ended");
    else this.send(phone, bytes.slice(FRAME_HEADER));
  }

  webSocketClose(socket, code) {
    this.disconnect(socket);
    this.end(socket, code === 1000 ? 1000 : 1012, "Disconnected");
  }

  webSocketError(socket) {
    this.disconnect(socket);
    this.end(socket, 1011, "Transport error");
  }

  disconnect(socket) {
    const source = socket.deserializeAttachment();
    if (!source) return;
    if (source.role === "host") {
      for (const [id, stream] of this.httpStreams) if (stream.host === source.id) this.closeHttp(id);
      for (const phone of this.state.getWebSockets("phone")) {
        if (phone.deserializeAttachment()?.host === source.id) this.end(phone, 1012, "PC disconnected");
      }
    } else {
      this.send(this.state.getWebSockets(source.host)[0], frame(CLOSE, source.id));
    }
  }

  send(socket, bytes) {
    if (socket?.readyState !== 1) return false;
    try { socket.send(bytes); return true; } catch { return false; }
  }

  end(socket, code, reason) {
    try { socket.close(code, reason); } catch { /* socket already closed */ }
  }
}

function frame(kind, id, data = new Uint8Array()) {
  const bytes = new Uint8Array(FRAME_HEADER + data.length);
  bytes[0] = kind;
  for (let i = 0; i < 16; i++) bytes[i + 1] = Number.parseInt(id.slice(i * 2, i * 2 + 2), 16);
  bytes.set(data, FRAME_HEADER);
  return bytes;
}
