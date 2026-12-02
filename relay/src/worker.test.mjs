import assert from "node:assert/strict";
import { test } from "node:test";
import worker, { RelayRoom } from "./worker.mjs";

const route = "a".repeat(32);
const operatorKey = "x".repeat(43);
const hostKey = "h".repeat(43);
const phoneKey = "p".repeat(43);

function roomFixture() {
  const stored = new Map();
  const byTag = new Map();
  const storage = { get: key => stored.get(key), put: (key, value) => stored.set(key, value), delete: key => stored.delete(key) };
  storage.transaction = callback => callback(storage);
  return { room: new RelayRoom({ storage, getWebSockets: tag => byTag.get(tag) || [] }), stored, byTag };
}

function socket(role, id, host = id) {
  return {
    readyState: 1, sent: [], closed: [],
    deserializeAttachment: () => ({ role, id, host }),
    send(value) { this.sent.push(new Uint8Array(value)); },
    close(code) { this.closed.push(code); this.readyState = 3; }
  };
}

test("public provisioning requires the operator key and provisions scoped credentials", async () => {
  const { room, stored } = roomFixture();
  const env = { PROVISION_TOKEN: operatorKey, ROOMS: { getByName: id => {
    assert.match(id, /^[a-f0-9]{32}$/);
    return { fetch: (url, init) => room.fetch(new Request(url, init)) };
  } } };
  const url = "https://relay.example/v1/provision";
  assert.equal((await worker.fetch(new Request(url, { method: "POST" }), env)).status, 401);
  const headers = { Authorization: "Bearer " + operatorKey };
  const provision = await worker.fetch(new Request(url, { method: "POST", headers }), env);
  assert.equal(provision.status, 201);
  const result = await provision.json();
  assert.notEqual(result.host, result.phone);
  assert.equal(stored.get("credentials").host.length, 32);
  assert.equal(JSON.stringify([...stored]).includes(result.host), false);
  assert.equal((await worker.fetch(new Request(url + "/" + result.route, { method: "DELETE" }), env)).status, 401);
  assert.equal((await worker.fetch(new Request(url + "/" + result.route, { method: "DELETE", headers }), env)).status, 200);
  assert.equal(stored.has("credentials"), false);
  assert.equal((await worker.fetch(new Request("https://relay.example/provision", {
    method: "POST", headers
  }), env)).status, 404);
});

test("unrelated credentials and swapped phone/host roles cannot connect", async () => {
  const { room } = roomFixture();
  const provision = new Request("https://internal/provision", {
    method: "POST", body: JSON.stringify({ host: hostKey, phone: phoneKey })
  });
  assert.equal((await room.fetch(provision)).status, 201);
  const request = (role, key) => new Request("https://relay.example/v1/rooms/" + route + "/" + role, {
    headers: { Authorization: "Bearer " + key, Upgrade: "websocket" }
  });
  assert.equal((await room.fetch(request("host", phoneKey))).status, 401);
  assert.equal((await room.fetch(request("phone", hostKey))).status, 401);
  assert.equal((await room.fetch(request("phone", phoneKey))).status, 503);
});

test("one-time setup codes require the operator to issue and can be redeemed only once", async () => {
  const { room, stored } = roomFixture();
  const env = { PROVISION_TOKEN: operatorKey, ROOMS: { getByName: () => ({
    fetch: (url, init) => room.fetch(new Request(url, init))
  }) } };
  const base = "https://relay.example/v1/enrollments";
  const post = (url, key) => worker.fetch(new Request(url, {
    method: "POST", headers: { Authorization: "Bearer " + key }
  }), env);
  assert.equal((await post(base, phoneKey)).status, 401);
  const issued = await post(base, operatorKey);
  assert.equal(issued.status, 201);
  const { code, expiresAt } = await issued.json();
  assert.ok(expiresAt > Date.now());
  const [name, proof] = code.split(".");
  assert.equal(stored.has("credentials"), false);
  assert.equal(JSON.stringify([...stored]).includes(proof), false);
  assert.equal((await post(base + "/" + name, hostKey)).status, 401);
  const claim = await post(base + "/" + name, proof);
  assert.equal(claim.status, 201);
  const share = await claim.json();
  assert.equal(share.route, name);
  assert.notEqual(share.host, share.phone);
  assert.equal(stored.has("enrollment"), false);
  assert.equal((await post(base + "/" + name, proof)).status, 401);
});

test("bytes remain opaque and only reach the matching host generation", () => {
  const { room, byTag } = roomFixture();
  const oldId = "1".repeat(32), currentId = "2".repeat(32), streamId = "3".repeat(32);
  const old = socket("host", oldId), current = socket("host", currentId);
  const phone = socket("phone", streamId, currentId);
  byTag.set(oldId, [old]);
  byTag.set(currentId, [current]);
  byTag.set(streamId, [phone]);
  byTag.set("phone", [phone]);
  const encrypted = Uint8Array.of(22, 3, 1, 9, 0, 255);
  room.webSocketMessage(phone, encrypted.buffer);
  assert.equal(current.sent.length, 1);
  assert.equal(old.sent.length, 0);
  assert.deepEqual(current.sent[0].slice(17), encrypted);
  room.webSocketMessage(old, current.sent[0].buffer);
  assert.equal(phone.sent.length, 0);
  room.webSocketMessage(current, current.sent[0].buffer);
  assert.deepEqual(phone.sent, [encrypted]);
  room.webSocketClose(old, 1000);
  assert.deepEqual(phone.closed, []);
  room.webSocketClose(current, 1000);
  assert.deepEqual(phone.closed, [1012]);
});

test("oversized or text data cannot be forwarded", () => {
  const { room } = roomFixture();
  const phone = socket("phone", route, route);
  room.webSocketMessage(phone, new ArrayBuffer(32_769));
  assert.deepEqual(phone.closed, [1009]);
  const host = socket("host", route);
  room.webSocketMessage(host, "not a tunnel frame");
  assert.deepEqual(host.closed, [1003]);
});

test("HTTPS phone streams authenticate, carry bytes in order, and drain an orderly disconnect", async () => {
  const { room, byTag } = roomFixture();
  await room.fetch(new Request("https://internal/provision", {
    method: "POST", body: JSON.stringify({ host: hostKey, phone: phoneKey })
  }));
  const hostId = "1".repeat(32);
  const host = socket("host", hostId);
  byTag.set("host", [host]);
  byTag.set(hostId, [host]);
  const base = "https://relay.example/v1/rooms/" + route + "/http";
  const call = (url, method, token, body) => room.fetch(new Request(url, {
    method, body, headers: {
      Authorization: "Bearer " + token,
      ...(body ? { "Content-Length": String(body.length) } : {})
    }
  }));
  assert.equal((await call(base, "POST", hostKey)).status, 401);
  const opened = await call(base, "POST", phoneKey);
  assert.equal(opened.status, 201);
  const stream = (await opened.json()).stream;
  const path = base + "/" + stream;
  assert.equal(host.sent[0][0], 1);
  assert.equal((await call(path, "POST", hostKey, Uint8Array.of(1))).status, 401);
  assert.equal((await call(path, "POST", phoneKey, Uint8Array.of(10, 15))).status, 204);
  assert.deepEqual(host.sent[1].slice(17), Uint8Array.of(10, 15));
  const frame = (type, values) => Uint8Array.of(type, ...host.sent[0].slice(1, 17), ...values).buffer;
  room.webSocketMessage(host, frame(2, [20, 21]));
  room.webSocketMessage(host, frame(2, [22]));
  room.webSocketMessage(host, frame(3, []));
  assert.deepEqual(new Uint8Array(await (await call(path, "GET", phoneKey)).arrayBuffer()), Uint8Array.of(20, 21));
  assert.deepEqual(new Uint8Array(await (await call(path, "GET", phoneKey)).arrayBuffer()), Uint8Array.of(22));
  assert.equal((await call(path, "GET", phoneKey)).status, 410);
  assert.equal(room.httpStreams.size, 0);
});
