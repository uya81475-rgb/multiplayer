/**
 * CloudFriends relay service.
 * One host and up to seven guests per room.
 * Binary frames are multiplexed by a 32-bit guest ID.
 */
const ROOM_CODE_BYTES = 12;
const HOST_TOKEN_BYTES = 32;
const ROOM_TTL_MS = 3 * 60 * 60 * 1000;
const MAX_GUESTS = 7;

function randomToken(bytes) {
  const data = new Uint8Array(bytes);
  crypto.getRandomValues(data);
  let binary = "";
  for (const value of data) binary += String.fromCharCode(value);
  return btoa(binary).replace(/\\+/g, "-").replace(/\\//g, "_").replace(/=+$/g, "");
}

function randomGuestId(existing) {
  for (let attempt = 0; attempt < 20; attempt++) {
    const bytes = new Uint32Array(1);
    crypto.getRandomValues(bytes);
    const id = bytes[0] >>> 0;
    if (id !== 0 && !existing.has(id)) return id;
  }
  throw new Error("guest_id_exhausted");
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

function guestSockets(ctx) {
  return ctx.getWebSockets("guest");
}

function findGuest(ctx, guestId) {
  return guestSockets(ctx).find((socket) => socket.deserializeAttachment()?.guestId === guestId);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (url.pathname === "/health" && request.method === "GET") {
      return json({ ok: true, service: "CloudFriends relay", protocol: 1, maxGuests: MAX_GUESTS });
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
        maxGuests: MAX_GUESTS,
      }, 201);
    }

    const match = url.pathname.match(/^\\/api\\/rooms\\/([A-Za-z0-9_-]{12,24})\\/connect$/);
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
      await this.ctx.storage.put({ hostToken: body.hostToken, expiresAt: body.expiresAt });
      await this.ctx.storage.setAlarm(body.expiresAt);
      return json({ ok: true }, 201);
    }

    if (url.pathname !== "/connect" || request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
      return json({ error: "not_found" }, 404);
    }

    const setup = await this.ctx.storage.get(["hostToken", "expiresAt"]);
    const hostToken = setup.get("hostToken");
    const expiresAt = setup.get("expiresAt");
    if (!hostToken || !expiresAt || expiresAt <= Date.now()) return json({ error: "room_expired" }, 410);

    const role = url.searchParams.get("role");
    if (role !== "host" && role !== "guest") return json({ error: "invalid_role" }, 400);
    if (role === "host" && url.searchParams.get("token") !== hostToken) {
      return json({ error: "invalid_host_token" }, 403);
    }

    if (role === "host" && this.ctx.getWebSockets("host").length > 0) {
      return json({ error: "host_already_connected" }, 409);
    }
    if (role === "guest" && this.ctx.getWebSockets("host").length === 0) {
      return json({ error: "host_offline" }, 409);
    }

    let guestId = null;
    if (role === "guest") {
      const guests = guestSockets(this.ctx);
      if (guests.length >= MAX_GUESTS) return json({ error: "guest_slots_full", maxGuests: MAX_GUESTS }, 409);
      const existing = new Set(guests.map((socket) => socket.deserializeAttachment()?.guestId).filter(Boolean));
      guestId = randomGuestId(existing);
    }

    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];
    server.serializeAttachment(role === "host" ? { role } : { role, guestId });
    this.ctx.acceptWebSocket(server, [role]);
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(socket, message) {
    const attachment = socket.deserializeAttachment();
    const role = attachment?.role;
    if (!role) {
      socket.close(1008, "missing_role");
      return;
    }
    if (typeof message !== "string" && message.byteLength > 65536) {
      socket.close(1009, "message_too_large");
      return;
    }

    if (role === "guest") {
      const host = this.ctx.getWebSockets("host")[0];
      if (!host) {
        socket.close(1012, "host_disconnected");
        return;
      }
      if (typeof message === "string") {
        if (message === "CONNECT") {
          try { host.send(`CONNECT:${attachment.guestId}`); }
          catch { socket.close(1011, "host_unavailable"); }
        }
        return;
      }
      const payload = new Uint8Array(message);
      const frame = new Uint8Array(4 + payload.byteLength);
      new DataView(frame.buffer).setUint32(0, attachment.guestId, false);
      frame.set(payload, 4);
      try { host.send(frame); } catch { socket.close(1011, "relay_failed"); }
      return;
    }

    if (typeof message === "string") {
      const failed = message.match(/^HOST_CONNECT_FAILED:(\\d+)$/);
      if (failed) {
        const guest = findGuest(this.ctx, Number(failed[1]));
        if (guest) {
          try { guest.send("HOST_CONNECT_FAILED"); } catch { /* disconnected */ }
        }
      }
      return;
    }

    const frame = new Uint8Array(message);
    if (frame.byteLength < 4) return;
    const guestId = new DataView(frame.buffer, frame.byteOffset, frame.byteLength).getUint32(0, false);
    const guest = findGuest(this.ctx, guestId);
    if (guest) {
      try { guest.send(frame.slice(4)); }
      catch { try { guest.close(1011, "relay_failed"); } catch { /* closed */ } }
    }
  }

  webSocketClose(socket, code, reason) {
    this.handleDisconnect(socket, code, reason);
  }

  webSocketError(socket) {
    this.handleDisconnect(socket, 1011, "socket_error");
  }

  handleDisconnect(socket, code, reason) {
    const attachment = socket.deserializeAttachment();
    try { socket.close(code, reason); } catch { /* already closed */ }
    if (attachment?.role === "host") {
      for (const guest of guestSockets(this.ctx)) {
        try { guest.close(1012, "host_disconnected"); } catch { /* already closed */ }
      }
    } else if (attachment?.role === "guest") {
      const host = this.ctx.getWebSockets("host")[0];
      if (host) {
        try { host.send(`DISCONNECT:${attachment.guestId}`); } catch { /* host gone */ }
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
