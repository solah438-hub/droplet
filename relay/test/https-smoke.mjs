import assert from "node:assert/strict";
import { once } from "node:events";
import { createRequire } from "node:module";

const [operatorOrigin, clientOrigin, dependencies] = process.argv.slice(2);
const operator = process.env.DROPLET_PROVISION_TOKEN;
const { WebSocket } = createRequire(dependencies)("ws");
const call = (origin, path, token, method, body) => fetch(origin + path, {
  method, body, headers: { Authorization: "Bearer " + token }, signal: AbortSignal.timeout(12_000)
});
const event = (socket, name) => once(socket, name, { signal: AbortSignal.timeout(8_000) });
const sockets = [];
const connect = async (prefix, key) => {
  const host = new WebSocket(clientOrigin.replace(/^http/, "ws") + prefix + "/host", {
    headers: { Authorization: "Bearer " + key }
  });
  sockets.push(host);
  await event(host, "open");
  return host;
};

const provision = await call(operatorOrigin, "/v1/provision", operator, "POST");
assert.equal(provision.status, 201);
const room = await provision.json();
assert.match(room.route, /^[a-f0-9]{32}$/);
const prefix = "/v1/rooms/" + room.route;
const http = (suffix, method, bytes) => call(clientOrigin, prefix + "/http" + suffix, room.phone, method, bytes);
try {
  assert.equal((await http("", "POST")).status, 503);
  let host = await connect(prefix, room.host);
  const opening = event(host, "message");
  const created = await http("", "POST");
  assert.equal(created.status, 201);
  const { stream } = await created.json();
  assert.match(stream, /^[a-f0-9]{32}$/);
  const path = "/" + stream;
  const [open] = await opening;
  assert.equal(open[0], 1);
  assert.equal(open.subarray(1).toString("hex"), stream);
  assert.equal((await call(clientOrigin, prefix + "/http" + path, room.host, "GET")).status, 401);
  const outgoing = event(host, "message");
  const opaque = Buffer.from([22, 3, 3, 1, 5, 92, 255]);
  assert.equal((await http(path, "POST", opaque)).status, 204);
  const [sent] = await outgoing;
  assert.equal(sent[0], 2);
  assert.deepEqual(sent.subarray(1, 17), open.subarray(1));
  assert.deepEqual(sent.subarray(17), opaque);
  const receive = http(path, "GET");
  host.send(sent);
  const response = await receive;
  assert.equal(response.status, 200);
  assert.deepEqual(Buffer.from(await response.arrayBuffer()), opaque);

  const hostClosed = event(host, "close");
  host.close(1000);
  await hostClosed;
  assert.equal((await http(path, "GET")).status, 410);
  host = await connect(prefix, room.host);
  const reopening = event(host, "message");
  const reopened = await http("", "POST");
  assert.equal(reopened.status, 201);
  const next = (await reopened.json()).stream;
  assert.notEqual(next, stream);
  await reopening;
  const closing = event(host, "message");
  assert.equal((await http("/" + next, "DELETE")).status, 204);
  assert.equal((await closing)[0][0], 3);
  console.log("HTTPS frames passed in both directions, rejected the host token, and recovered after the host reconnected.");
} finally {
  for (const socket of sockets) socket.terminate();
  assert.equal((await call(operatorOrigin, "/v1/provision/" + room.route, operator, "DELETE")).status, 200);
}
