import assert from "node:assert/strict";
import { once } from "node:events";
import { createRequire } from "node:module";

const [origin, suppliedToken, dependencies] = process.argv.slice(2);
const provisionToken = suppliedToken === "--env" ? process.env.DROPLET_PROVISION_TOKEN : suppliedToken;
const { WebSocket } = createRequire(dependencies)("ws");
const sockets = [];
let roomId;
const timeout = AbortSignal.timeout(15_000);
const wait = (socket, event) => once(socket, event, { signal: timeout });
const connect = async (path, token) => {
  const socket = new WebSocket(origin.replace(/^http/, "ws") + path, { headers: { Authorization: "Bearer " + token } });
  sockets.push(socket);
  await wait(socket, "open");
  return socket;
};
try {
  assert.deepEqual(await (await fetch(origin + "/health", { signal: timeout })).json(), { service: "droplet-relay", version: 1 });
  const provision = await fetch(origin + "/v1/provision", {
    method: "POST", headers: { Authorization: "Bearer " + provisionToken }, signal: timeout
  });
  assert.equal(provision.status, 201, await provision.clone().text());
  const room = await provision.json();
  roomId = room.route;
  const prefix = "/v1/rooms/" + room.route;
  const host = await connect(prefix + "/host", room.host);
  const requested = wait(host, "message");
  const phone = await connect(prefix + "/phone", room.phone);
  const [open] = await requested;
  assert.equal(open[0], 1);
  assert.equal(open.length, 17);
  const outbound = wait(host, "message");
  const opaque = Buffer.from([22, 3, 3, 1, 5, 92, 255]);
  phone.send(opaque);
  const [data] = await outbound;
  assert.equal(data[0], 2);
  assert.deepEqual(data.subarray(1, 17), open.subarray(1));
  assert.deepEqual(data.subarray(17), opaque);
  const inbound = wait(phone, "message");
  host.send(data);
  assert.deepEqual((await inbound)[0], opaque);

  const closed = wait(phone, "close");
  host.close(1000);
  assert.equal((await closed)[0], 1012);
  const restarted = await connect(prefix + "/host", room.host);
  const newStream = wait(restarted, "message");
  await connect(prefix + "/phone", room.phone);
  const [next] = await newStream;
  assert.equal(next[0], 1);
  assert.notDeepEqual(next.subarray(1), open.subarray(1));
  console.log("Local Cloudflare Worker provisioned the room, relayed bytes in both directions, and recovered after the host reconnected.");
} finally {
  for (const socket of sockets) socket.terminate();
  if (roomId) {
    const revoked = await fetch(origin + "/v1/provision/" + roomId, {
      method: "DELETE", headers: { Authorization: "Bearer " + provisionToken }, signal: AbortSignal.timeout(5_000)
    });
    assert.equal(revoked.status, 200, "Could not revoke the temporary test room");
  }
}
