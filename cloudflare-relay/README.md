# CloudFriends Relay (Cloudflare Workers)

This folder contains the Cloudflare relay service used by CloudFriends. It is a transport component, not a Minecraft server: the host's own PC still runs the single-player world.

## Current protocol scope

- Host creates a short-lived room with `POST /api/rooms`.
- The service returns a high-entropy room code and a private host token.
- Host connects to `/api/rooms/{roomCode}/connect?role=host&token={hostToken}`.
- One guest can connect to the same path with `?role=guest`.
- Binary WebSocket frames are relayed between host and guest.
- Rooms expire after three hours; only one guest is supported in this first relay version.

The Forge 1.20.1 mod now includes an initial local TCP-to-WebSocket bridge and UI buttons for publishing a world and joining with a code. The end-to-end path has not yet been verified with two separate PCs, so treat it as experimental until that test passes.

## Deploy to a free Cloudflare Workers account

Requirements: Node.js 20+ and a Cloudflare account.

1. Install Wrangler: `npm install --global wrangler`.
2. In this directory, run `wrangler login` and finish the browser authorization.
3. Deploy: `wrangler deploy`.
4. Copy the deployed HTTPS URL, for example `https://cloudfriends-relay.<your-subdomain>.workers.dev`.
5. In Minecraft, install the same CloudFriends Forge 1.20.1 JAR on both PCs.
6. Open a singleplayer world on the host and press N. Paste the Worker URL into the Cloudflare Worker URL box, then choose **ワールドを公開**. The mod opens the world to LAN, creates a relay room, and copies the invite code.
7. On the guest PC, open Minecraft with the same mod, press N, paste the same Worker URL and invite code, then choose **コードで参加**.

The Durable Object uses SQLite storage, which is the backend supported for new Durable Objects on Cloudflare Workers Free. Free-plan quotas apply; exceeding a quota can cause requests to fail. See Cloudflare's current pricing and limits:
- https://developers.cloudflare.com/durable-objects/platform/pricing/
- https://developers.cloudflare.com/durable-objects/platform/limits/

## Security notes

- Treat room codes as temporary invitation secrets. Anyone who obtains a room code can occupy the guest slot.
- Never share the host token. It is only for the host process.
- The first transport version permits one guest per room to keep the TCP stream mapping unambiguous.
- The relay forwards binary payloads and does not inspect Minecraft credentials or packet contents.
- Use only with trusted friends. Additional authentication, invite revocation, multi-guest stream multiplexing, and abuse protection are future work.
