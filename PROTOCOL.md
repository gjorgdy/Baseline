# Baseline wire protocol

Baseline uses UTF-8 JSON text messages over a WebSocket connection. Clients connect with `ws://` on trusted networks or `wss://` through a TLS-terminating reverse proxy such as Caddy. Each WebSocket text message contains one JSON object; messages are not newline-delimited.

Every frame uses this envelope:

```json
{
  "version": 1,
  "type": "MESSAGE",
  "data": {},
  "timestamp": 1732990000000
}
```

- `version` is the protocol version. The current version is `1`.
- `type` is the frame type.
- `data` is an object containing the frame data.
- `timestamp` is the sender's Unix timestamp in milliseconds. It is informational and is not used for authentication or ordering.

All JSON property names use lower snake case.

Minecraft server authentication is optional and is configured per registered server with a random token. When a token has been issued for a server ID, the central server rejects registrations that do not present its matching token; a server without a configured token may still connect without authentication, but cannot request or receive whitelist snapshots. Tokens are sent in `HELLO`, so use `wss://` across untrusted networks and keep the TLS-terminating proxy-to-central-server connection on a trusted network. This does not authenticate administrative console commands.

## Connection and registration

### `HELLO`

**Direction:** Minecraft server/client → central server  
**Data fields:** `server_id` (string), `server_name` (string), optional `profile_picture_url` (HTTP(S) image URL), optional `server_token` (string)

```json
{
  "version": 1,
  "type": "HELLO",
  "data": {
    "server_id": "survival",
    "server_name": "Survival",
    "profile_picture_url": "https://example.com/survival.png",
    "server_token": "generated-server-credential"
  },
  "timestamp": 1732990000000
}
```

The server ID must be 1–128 characters and match `[a-z0-9]+(?:-[a-z0-9]+)*`. The server name must be 1–128 non-blank characters. When present, `profile_picture_url` must be a valid HTTP(S) URL. The central server stores it in the registered server record for future Discord webhook use. A server ID must not already be connected. When an operator has configured a token for the registered server ID, `server_token` must match it; central marks only that connection as authenticated.

### `WELCOME`

**Direction:** central server → Minecraft server/client  
**Data fields:**

```json
{
  "channel_prefix": "baseline",
  "global_channel_name": "global"
}
```

The central server sends `WELCOME` after registration, followed by one `NICK_SYNC` frame containing the nickname and highest-priority role-color dictionaries. Authenticated Minecraft servers also receive the initial `WHITELIST_SYNC` snapshot. The configured prefix and global channel name determine the relay channels `<channel_prefix>/<server-id>` and `<channel_prefix>/<global_channel_name>`.

### `QUIT`

**Direction:** Minecraft server/client → central server  
**Data fields:** none (`{}`)

Requests a clean disconnect. Closing the WebSocket also disconnects.

## Chat

### `MESSAGE`

**Direction:** Minecraft server/client → central server  
**Data fields:** `channel` (string), `user` (object), and `message` (string)

`user` contains a canonical UUID `id`, nullable string `nickname`, a `links` object mapping identity-provider names to provider IDs, and optional nullable `role_color` in `#RRGGBB` format. For example:

```json
{
  "channel": "baseline/survival",
  "user": {
    "id": "00000000-0000-0000-0000-000000000001",
    "nickname": "Alex",
    "role_color": "#55AAFF",
    "links": {
      "minecraft": "00000000-0000-0000-0000-000000000001"
    }
  },
  "message": "Hello"
}
```

The central server resolves any linked account and broadcasts its Baseline ID, current nickname, linked identities, and highest-priority assigned role color in the user object. It ignores supplied role colors for unlinked users. Otherwise, the supplied user identity is preserved. Message text must be 1–2000 non-blank characters. A server may send only to its own `<channel_prefix>/<server-id>` channel or to `<channel_prefix>/<global_channel_name>`.

## Image uploads

Minecraft servers send image uploads to the central server as one WebSocket binary message, not as a JSON text frame or a base64-encoded `MESSAGE`. The binary message layout is big-endian: four bytes `BIMG`, one format-version byte (`1`), a four-byte metadata length, UTF-8 JSON metadata, then exactly the declared number of raw image bytes. The header is limited to 4,096 bytes and the image to 8 MiB; these limits are independent of the 16,384-character JSON text-frame limit.

Metadata contains `channel`, `user`, `file_name`, `content_type`, nullable `caption`, and `byte_length`. The server-side Minecraft payload handler supplies the validated player identity; central derives the source server identity from the registered WebSocket connection and must not accept a client-supplied server ID as authoritative. Central validates that the channel is allowed for that connection before sending the attachment to its mapped Discord channel.

The Minecraft client-to-server custom payload is chunked separately: each chunk has a random upload ID, a zero-based chunk index, the total chunk count and byte length, safe filename, content type, nullable caption, and at most 16 KiB of image bytes. The server accepts ordered chunks, allows at most four incomplete uploads across players, binds assembly to the sending player UUID and channel, and expires incomplete uploads after 30 seconds. Client payloads do not supply a server identity, player UUID, or destination channel.

Supported content types are `image/png`, `image/jpeg`, `image/gif`, and `image/webp`; the filename must be a safe basename with a matching extension. The content signature must match the declared type. Captions are limited to 2,000 characters. Uploads are delivered as Discord file attachments and are not persisted or exposed through a hosted media URL.

### `CHAT`

**Direction:** central server → all connected Minecraft servers/clients  
**Data fields:** `source_server_id`, `source_server_name`, `channel`, `user` (object), and `message` (string)

`source_server_id` and `source_server_name` identify the origin. The `user` object describes a Baseline identity independently of any specific chat platform. A receiving Minecraft server displays messages from other server IDs and ignores its own echoed messages.

The `:core` module defines the shared `BaselineChatMessage` record and `BaselineProtocol.encodeChat` / `decodeChat` helpers for this frame.

### `EVENT`

**Direction:** Minecraft server/client → central server → all connected Minecraft servers/clients

**Data fields:** `source_server_id`, `source_server_name`, `channel`, `color`, and `title` are required. `icon`, `image`, and `content` are optional.

```json
{
  "version": 1,
  "type": "EVENT",
  "data": {
    "source_server_id": "survival",
    "source_server_name": "Survival",
    "channel": "baseline/survival",
    "color": 5614335,
    "title": "Player joined",
    "icon": null,
    "image": null,
    "content": "Alex joined the server"
  },
  "timestamp": 1732990000000
}
```

The central server broadcasts valid events to all connected servers/clients, including the source. It replaces the source identity with the identity registered for that connection. A server may publish events only to its own channel or `<channel_prefix>/<global_channel_name>`. `color` is a decimal RGB integer from `0` to `16777215`; `title` is 1–256 non-blank characters. `icon` and `image`, when present, must be HTTP(S) URLs up to 2,048 characters. `content`, when present, is limited to 2,000 characters. `icon` and `image` map to embed author icon and image, and `content` to the embed description. The registered server's profile picture URL is stored in the central server database for future Discord webhook delivery; it is not part of this event frame. Consumers ignore their own events; this lets the Minecraft server retain its native local announcements.

## Nicknames

### `NICK_REQUEST`

**Direction:** Minecraft server/client → central server  
**Data fields:** `player_uuid` (string)

Requests the current nickname and highest-priority role color for one player UUID. The central server responds with a `NICK` frame. An empty nickname means that no nickname is configured for that UUID; a missing role color means white.

### `NICK`

**Direction:** central server → Minecraft server/client  
**Data fields:** `player_uuid`, `nickname`, and `role_color` (strings)

Sent as the response to `NICK_REQUEST`. An empty nickname removes any current mapping. Role colors use `#RRGGBB`; `#FFFFFF` is the default.

### `NICK_SYNC`

**Direction:** central server → Minecraft server/client  
**Data fields:** `nicknames` and `role_colors`, objects mapping canonical player UUID strings to nickname and `#RRGGBB` strings

Replaces the client's display-name snapshot and marks initial registration complete. An empty object means no corresponding overrides are configured.

## Whitelist snapshots

### `WHITELIST_REQUEST`

- **Direction:** authenticated Minecraft server → central server
- **Data fields:** none (`{}`)

Requests a complete allowlist snapshot for the server identity established by its authenticated `HELLO`. Requests from unauthenticated connections are rejected. Minecraft mods send a request every 30 seconds while connected.

### `WHITELIST_SYNC`

- **Direction:** central server → authenticated Minecraft server
- **Data fields:** `server_id`, `snapshot_id`, `chunk_index`, `chunk_count`, and `player_uuids`

Each frame carries up to 200 canonical Minecraft UUID strings. A snapshot uses one UUID `snapshot_id`, zero-based chunk indices, and a `chunk_count` from 1 to 1,000. Empty allowlists are sent as one empty chunk. The mod applies a snapshot only after receiving every chunk, and verifies that `server_id` matches its configured server ID. The list includes linked Minecraft UUIDs whose account has the exact `whitelist` role scoped to that server or globally; other roles do not grant access.

The Minecraft mod persists the last complete snapshot with an HMAC keyed by the server token and bound to the server ID. It accepts a cached snapshot for at most one hour. Missing, invalid, tampered, wrong-server, or expired data denies new joins while whitelist enforcement is enabled.

## Errors

### `ERROR`

**Direction:** central server → Minecraft server/client  
**Data fields:** `message` (string)

Reports a rejected or malformed request, such as an invalid registration, a duplicate server ID, a channel the server is not allowed to publish to, or invalid message fields. The connection may remain open so the sender can continue after a request-level error; registration errors end registration.

## Channels

- `<channel_prefix>/<global_channel_name>` is the shared global channel. Both values are configured on the central server and sent in `WELCOME`; they default to `baseline` and `global`.
- `<channel_prefix>/<server-id>` is the channel assigned to a connected server.
- `local/<server-id>` is used only for local fallback display when a Minecraft server cannot reach the central service; it is not a publishable relay channel.

The central console command `say <channel> <message>` is local input, not a wire frame. It broadcasts a `CHAT` frame as the Baseline console identity. `global`, the configured global-channel name, or the full `<channel_prefix>/<channel_name>` select the global channel; a connected server ID or `<channel_prefix>/<server-id>` selects that server's channel. Invalid or disconnected channel names fall back to global.

## Limits

The central server rejects WebSocket text frames longer than 16,384 characters. Message text is limited to 2,000 characters. Registration names are limited to 128 characters; server IDs are limited to 128 characters.
