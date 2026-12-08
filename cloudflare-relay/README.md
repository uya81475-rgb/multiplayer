# CloudFriends Relay (Cloudflare Workers)

This folder contains the Cloudflare relay service used by CloudFriends. It is a transport component, not a Minecraft server: the host's own PC still runs the single-player world.

## Current protocol scope

- Host creates a short-lived room with `POST /api/rooms`.
- The service returns a high-entropy room code and a private host token.
- Host connects to `/api/rooms/{roomCode}/connect?role=host&token={hostToken}`.
- One guest can connect to the same path with `?role=guest`.
- Binary WebSocket frames are relayed between host and guest.
- Rooms expire after three hours; only one guest is supported in this first relay version.

**Important:** This is the relay foundation only. The Forge mod still needs the local TCP-to-WebSocket bridge and Minecraft connection-screen integration before an invitation can join a world. Do not treat the current mod build as supporting remote one-click joining yet.

## Deploy to a free Cloudflare Workers account

Requirements: Node.js 20+ and a Cloudflare account.

1. Install Wrangler: `npm install --global wrangler`.
2. In this directory, run `wrangler login` and finish the browser authorization.
3. Deploy: `wrangler deploy`.
4. Copy the deployed HTTPS URL, for example `https://cloudfriends-relay.<your-subdomain>.workers.dev`.
5. Set that URL as the relay endpoint in the Forge mod's CloudFriends settings when the client integration is added.

The Durable Object uses SQLite storage, which is the backend supported for new Durable Objects on Cloudflare Workers Free. Free-plan quotas apply; exceeding a quota can cause requests to fail. See Cloudflare's current pricing and limits:
- https://developers.cloudflare.com/durable-objects/platform/pricing/
- https://developers.cloudflare.com/durable-objects/platform/limits/

## Security notes

- Treat room codes as temporary invitation secrets. Anyone who obtains a room code can occupy the guest slot.
- Never share the host token. It is only for the host process.
- The first transport version permits one guest per room to keep the TCP stream mapping unambiguous.
- The relay forwards binary payloads and does not inspect Minecraft credentials or packet contents.
- Use only with trusted friends. Additional authentication, invite revocation, multi-guest stream multiplexing, and abuse protection are future work.
