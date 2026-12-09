/**
 * CloudFriends relay service.
 *
 * One host and one guest are supported per room in this first transport layer.
 * The room code is a high-entropy bearer capability; do not post it publicly.
 */
const ROOM_CODE_BYTES = 12;
const HOST_TOKEN_BYTES = 32;
const ROOM_TTL_MS = 3 * 60 * 60 * 1000;

function randomToken(bytes) {
  const data = new Uint8Array(bytes);
  crypto.getRandomValues(data);
  let binary = "";
  for (const value of data) binary += String.fromCharCode(value);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ ok: true, service: "CloudFriends relay", protocol: 1 });
    }

    if (url.pathname === "/api/rooms" && request.method === "POST") {
      const roomCode = randomToken(ROOM_CODE_BYTES);
      const hostToken = randomToken(HOST_TOKEN_BYTES);
      const id = env.ROOMS.idFromName(roomCode);
      const stub = env.ROOMS.get(id);
      const created = await stub.fetch("https://room.internal/create", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ hostToken, expiresAt: Date.now() + ROOM_TTL_MS }),
      });
      if (!created.ok) return json({ error: "room_creation_failed" }, 503);

      const wsProtocol = url.protocol === "https:" ? "wss:" : "ws:";
      return json({
        roomCode,
        hostToken,
        connectUrl: `${wsProtocol}//${url.host}/api/rooms/${roomCode}/connect`,
        expiresInSeconds: ROOM_TTL_MS / 1000,
        maxGuests: 1,
      }, 201);
    }

    const match = url.pathname.match(/^\/api\/rooms\/([A-Za-z0-9_-]{12,24})\/connect$/);
    if (match && request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const roomCode = match[1];
      const role = url.searchParams.get("role");
      if (role !== "host" && role !== "guest") return json({ error: "invalid_role" }, 400);
      const id = env.ROOMS.idFromName(roomCode);
      return env.ROOMS.get(id).fetch(new Request("https://room.internal/connect" + url.search, request));
    }

    return json({ error: "not_found" }, 404);
  },
};

export class Room {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
  }

  async fetch(request) {
    const url = new URL(request.url);

    if (url.pathname === "/create" && request.method === "POST") {
      const body = await request.json();
      if (typeof body.hostToken !== "string" || body.hostToken.length < 32 ||
          !Number.isFinite(body.expiresAt) || body.expiresAt <= Date.now()) {
        return json({ error: "invalid_room_setup" }, 400);
      }
      if (await this.ctx.storage.get("hostToken")) return json({ error: "room_exists" }, 409);
      await this.ctx.storage.put({
        hostToken: body.hostToken,
        expiresAt: body.expiresAt,
      });
      await this.ctx.storage.setAlarm(body.expiresAt);
      return json({ ok: true }, 201);
    }

    if (url.pathname !== "/connect" || request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
      return json({ error: "not_found" }, 404);
    }

    const setup = await this.ctx.storage.get(["hostToken", "expiresAt"]);
    const hostToken = setup.get("hostToken");
    const expiresAt = setup.get("expiresAt");
    if (!hostToken || !expiresAt || expiresAt <= Date.now()) {
      return json({ error: "room_expired" }, 410);
    }

    const role = url.searchParams.get("role");
    if (role !== "host" && role !== "guest") return json({ error: "invalid_role" }, 400);
    if (role === "host" && url.searchParams.get("token") !== hostToken) {
      return json({ error: "invalid_host_token" }, 403);
    }

    const sameRole = this.ctx.getWebSockets(role);
    if (sameRole.length > 0) {
      return json({ error: role === "host" ? "host_already_connected" : "guest_slot_full" }, 409);
    }
    if (role === "guest" && this.ctx.getWebSockets("host").length === 0) {
      return json({ error: "host_offline" }, 409);
    }

    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];
    server.serializeAttachment({ role });
    this.ctx.acceptWebSocket(server, [role]);
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(socket, message) {
    const role = socket.deserializeAttachment()?.role;
    if (!role) {
      socket.close(1008, "missing_role");
      return;
    }
    if (typeof message !== "string" && message.byteLength > 65536) {
      socket.close(1009, "message_too_large");
      return;
    }

    const peerRole = role === "host" ? "guest" : "host";
    for (const peer of this.ctx.getWebSockets(peerRole)) {
      try {
        peer.send(message);
      } catch {
        try { peer.close(1011, "relay_failed"); } catch { /* already closed */ }
      }
    }
  }

  webSocketClose(socket, code, reason) {
    const role = socket.deserializeAttachment()?.role;
    try { socket.close(code, reason); } catch { /* already closed */ }
    if (role === "host") {
      for (const guest of this.ctx.getWebSockets("guest")) {
        try { guest.close(1012, "host_disconnected"); } catch { /* already closed */ }
      }
    } else if (role === "guest") {
      for (const host of this.ctx.getWebSockets("host")) {
        try { host.send("GUEST_DISCONNECTED"); } catch { /* already closed */ }
      }
    }
  }

  webSocketError(socket) {
    const role = socket.deserializeAttachment()?.role;
    try { socket.close(1011, "socket_error"); } catch { /* already closed */ }
    if (role === "host") {
      for (const guest of this.ctx.getWebSockets("guest")) {
        try { guest.close(1012, "host_disconnected"); } catch { /* already closed */ }
      }
    } else if (role === "guest") {
      for (const host of this.ctx.getWebSockets("host")) {
        try { host.send("GUEST_DISCONNECTED"); } catch { /* already closed */ }
      }
    }
  }

  async alarm() {
    for (const socket of this.ctx.getWebSockets()) {
      try { socket.close(1001, "room_expired"); } catch { /* already closed */ }
    }
    await this.ctx.storage.deleteAll();
  }
}
