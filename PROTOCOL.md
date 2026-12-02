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

There is no application-level authentication. With `wss://`, traffic between the client and the TLS-terminating proxy is encrypted; configure the proxy-to-central-server connection on a trusted local network.

## Connection and registration

### `HELLO`

**Direction:** Minecraft server/client → central server  
**Data fields:** `server_id` (string), `server_name` (string), optional `profile_picture_url` (HTTP(S) image URL)

```json
{
  "version": 1,
  "type": "HELLO",
  "data": {
    "server_id": "survival",
    "server_name": "Survival",
    "profile_picture_url": "https://example.com/survival.png"
  },
  "timestamp": 1732990000000
}
```

The server ID must be 1–128 characters and match `[a-z0-9]+(?:-[a-z0-9]+)*`. The server name must be 1–128 non-blank characters. When present, `profile_picture_url` must be a valid HTTP(S) URL. The central server stores it in the registered server record for future Discord webhook use. A server ID must not already be connected.

### `WELCOME`

**Direction:** central server → Minecraft server/client  
**Data fields:** none (`{}`)

The central server sends `WELCOME` after registration, then sends one `NICK` frame per configured nickname, followed by `NICK_END`.

### `QUIT`

**Direction:** Minecraft server/client → central server  
**Data fields:** none (`{}`)

Requests a clean disconnect. Closing the WebSocket also disconnects.

## Chat

### `MESSAGE`

**Direction:** Minecraft server/client → central server  
**Data fields:** `channel`, `player_uuid`, `player_name`, and `message` (all strings)

The UUID must be canonical. The player name must be 1–128 non-blank characters. Message text must be 1–2000 non-blank characters. A server may send only to its own `baseline/<server-id>` channel or to `baseline/global`.

### `CHAT`

**Direction:** central server → all connected Minecraft servers/clients  
**Data fields:** `source_server_id`, `source_server_name`, `channel`, `player_uuid`, `player_name`, and `message` (all strings)

The central server resolves the player name from its UUID-keyed nickname store before broadcasting. `source_server_id` and `source_server_name` identify the origin. A receiving Minecraft server displays messages from other server IDs and ignores its own echoed messages.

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

The central server broadcasts valid events to all connected servers/clients, including the source. It replaces the source identity with the identity registered for that connection. A server may publish events only to its own channel or `baseline/global`. `color` is a decimal RGB integer from `0` to `16777215`; `title` is 1–256 non-blank characters. `icon` and `image`, when present, must be HTTP(S) URLs up to 2,048 characters. `content`, when present, is limited to 2,000 characters. `icon` and `image` map to embed author icon and image, and `content` to the embed description. The registered server's profile picture URL is stored in the central server database for future Discord webhook delivery; it is not part of this event frame. Consumers ignore their own events; this lets the Minecraft server retain its native local announcements.

## Nicknames

### `NICK_REQUEST`

**Direction:** Minecraft server/client → central server  
**Data fields:** `player_uuid` (string)

Requests the current nickname mapping for one player UUID. The central server responds with a `NICK` frame. An empty nickname means that no nickname is configured for that UUID.

### `NICK`

**Direction:** central server → Minecraft server/client  
**Data fields:** `player_uuid` and `nickname` (strings)

An empty nickname removes any current mapping. During initial synchronization, the central server sends one `NICK` frame for each configured mapping. After all snapshot entries, it sends `NICK_END`. Later `NICK` frames are sent in response to `NICK_REQUEST`.

The nickname file accepts names of 1–32 characters, using letters, numbers, underscores, and spaces; leading and trailing spaces are disallowed.

### `NICK_END`

**Direction:** central server → Minecraft server/client  
**Data fields:** none (`{}`)

Marks the end of the initial nickname snapshot. Minecraft servers finish reading the snapshot before marking their relay connection ready.

## Errors

### `ERROR`

**Direction:** central server → Minecraft server/client  
**Data fields:** `message` (string)

Reports a rejected or malformed request, such as an invalid registration, a duplicate server ID, a channel the server is not allowed to publish to, or invalid message fields. The connection may remain open so the sender can continue after a request-level error; registration errors end registration.

## Channels

- `baseline/global` is the shared global channel.
- `baseline/<server-id>` is the channel assigned to a connected server.
- `local/<server-id>` is used only for local fallback display when a Minecraft server cannot reach the central service; it is not a publishable relay channel.

The central console command `say <channel> <message>` is local input, not a wire frame. It broadcasts a `CHAT` frame as the Baseline console identity. `global` and `baseline/global` select global; a connected server ID or `baseline/<server-id>` selects that server's channel. Invalid or disconnected channel names fall back to global.

## Limits

The central server rejects WebSocket text frames longer than 16,384 characters. Message text is limited to 2,000 characters. Registration names are limited to 128 characters; server IDs are limited to 128 characters.
