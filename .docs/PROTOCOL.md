# Baseline wire protocol

Baseline uses UTF-8 JSON text messages over a WebSocket connection. Clients connect with `ws://` on trusted networks or `wss://` through a TLS-terminating reverse proxy such as Caddy. Each WebSocket text message contains one JSON object; messages are not newline-delimited.

Every frame uses this envelope:

```json
{
  "version": 9,
  "type": "MESSAGE",
  "data": {}
}
```

- `version` is the protocol version. The current version is `9`; older protocol versions are rejected.
- `type` is the frame type.
- `data` is an object containing the frame data.

Frame envelopes do not include an informational timestamp: supported receivers do not consume it for diagnostics or ordering, and features that need timestamps use their own observation times. Protocol data fields use lower snake case.

Game-server authentication is required for every connection. Register each server through the central console to generate its random token; central stores only a hash and resolves the registered server identity from that token. Missing or unmatched tokens are rejected. Tokens are sent in `HELLO`, so use `wss://` across untrusted networks and keep the TLS-terminating proxy-to-central-server connection on a trusted network. This does not authenticate administrative console commands.

## Connection and registration

### `HELLO`

**Direction:** game server → central server<br>
**Data fields:** `server_name` (string), `platform` (`minecraft` or `hytale`), `server_token` (string), optional `profile_picture_url` (HTTP(S) image URL), `whitelist_server_id` (string or null), and `whitelist_role_id` (string); whitelist selectors are optional

```json
{
  "version": 9,
  "type": "HELLO",
  "data": {
    "server_name": "Survival",
    "platform": "minecraft",
    "profile_picture_url": "https://example.com/survival.png",
    "server_token": "generated-server-credential",
    "whitelist_server_id": null,
    "whitelist_role_id": "whitelist"
  }
}
```

The server name must be 1–128 non-blank characters. `platform` is required and must be `minecraft` or `hytale`. `server_token` must match a token generated for a registered server; the central server uses it to determine the connection's server ID, and any client-supplied `server_id` is ignored. A server token binds to the first platform that authenticates it; subsequent connections claiming another platform are rejected. A registered server ID must not already be connected. When present, `profile_picture_url` must be a valid HTTP(S) URL. The central server stores it in the registered server record for future Discord webhook use. Older server records are bound to Minecraft during database migration. Older protocol clients are not supported; update Central and game integrations together. Older clients may omit the whitelist selectors; central then uses the `whitelist` role in the authenticated server scope and global scope. `whitelist_server_id` set to `"*"` selects only the global scope; a concrete server ID selects that scope plus global roles. During registration, central creates the selected whitelist role in its primary scope if it does not exist: the authenticated server scope by default, the global scope for `"*"`, or the configured server scope. Existing role definitions are left unchanged.

### `WELCOME`

**Direction:** central server → authenticated game server<br>
**Data fields:**

```json
{
  "network_scope": "baseline",
  "server_scope": "survival",
  "general_channel_name": "general"
}
```

The central server sends `WELCOME` after registration, followed by a chunked `SYNC` snapshot of currently online players. The client requests profile updates for online players with `USER_SUBSCRIBE`; profile data is held only while the player is online. Authenticated game servers also receive the initial `WHITELIST_SYNC` snapshot. `network_scope` is available to every connected server; `server_scope` is the authenticated `server_id` and names that server's private local scope; `general_channel_name` is the configurable channel suffix. These values determine `<network_scope>/<general_channel_name>` and `<server_id>/<general_channel_name>`. A server ID equal to the network scope is rejected.

### `SYNC`

**Direction:** central server → authenticated game server<br>

**Data fields:** `snapshot_id`, `chunk_index`, `chunk_count`, and `online_players`

Each chunk carries up to 40 online-player entries (`server_id`, `platform`, canonical `player_uuid`, and `username`). The chunks share a UUID `snapshot_id`, use zero-based indices, and have a `chunk_count` from 1 to 1,000. Empty lists are represented by empty arrays; an empty initial state is sent as one chunk. Clients apply the complete snapshot only after receiving every chunk. `online_players` is derived from the latest status reported by connected game servers. Later changes are delivered separately as `PLAYER_PRESENCE` deltas.

### `DISCORD_EMOJI_SNAPSHOT`

**Direction:** central server → authenticated Minecraft game server<br>
**Data fields:** `snapshot_id`, `chunk_index`, `chunk_count`, and `emojis`

Each chunk carries up to 64 emoji entries with a Discord `name`, snowflake `id`, and `animated` boolean. The full snapshot is capped at 1,000 entries and 16 chunks. The Minecraft server assembles all chunks before forwarding the complete snapshot to clients that advertise Baseline's optional `baseline:discord_emoji_snapshot` play payload. The server sends the cached snapshot to clients as they join; vanilla clients and clients without Baseline do not need to register or handle this payload. An empty snapshot clears stale guild emoji data.

### `QUIT`

**Direction:** authenticated game server → central server<br>
**Data fields:** none (`{}`)

Requests a clean disconnect. Closing the WebSocket also disconnects.

## Chat

### `MESSAGE`

**Direction:** authenticated game server → central server<br>
**Data fields:** `channel` (string), `user` (object), and `message` (string)

`user` contains a canonical UUID `id`, nullable string `nickname`, a `links` object mapping identity-provider names to provider IDs, and optional nullable `role_color` in `#RRGGBB` format. For example:

```json
{
  "channel": "survival/general",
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

The central server resolves any linked account and broadcasts its Baseline ID, current nickname, linked identities, and highest-priority assigned role color in the user object. It ignores supplied role colors for unlinked users. Otherwise, the supplied user identity is preserved. Message text must be 1–2000 non-blank characters. A server may publish only to `<server_id>/<general_channel_name>` or `<network_scope>/<general_channel_name>`; central routes the message only to members of that channel's audience.

## Image uploads

Minecraft servers send image uploads to the central server as one WebSocket binary message, not as a JSON text frame or a base64-encoded `MESSAGE`. The binary message layout is big-endian: four bytes `BIMG`, one format-version byte (`1`), a four-byte metadata length, UTF-8 JSON metadata, then exactly the declared number of raw image bytes. The header is limited to 4,096 bytes and the image to 8 MiB; these limits are independent of the 16,384-character JSON text-frame limit.

Metadata contains `channel`, `user`, `file_name`, `content_type`, nullable `caption`, and `byte_length`. The server-side Minecraft payload handler supplies the validated player identity; central derives the source server identity from the registered WebSocket connection and must not accept a client-supplied server ID as authoritative. Central validates the channel against the publishing server's server-ID channel and the network channel before sending the attachment to its mapped Discord channel; the image-share chat notice is delivered only to that channel's audience.

The Minecraft client-to-server custom payload is chunked separately: each chunk has a random upload ID, a zero-based chunk index, the total chunk count and byte length, safe filename, content type, nullable caption, and at most 16 KiB of image bytes. The server accepts ordered chunks, allows at most four incomplete uploads across players, binds assembly to the sending player UUID and channel, and expires incomplete uploads after 30 seconds. Client payloads do not supply a server identity, player UUID, or destination channel.

Supported content types are `image/png`, `image/jpeg`, `image/gif`, and `image/webp`; the filename must be a safe basename with a matching extension. The content signature must match the declared type. Captions are limited to 2,000 characters. Uploads are delivered as Discord file attachments; Baseline does not persist them or host them. After Discord accepts the upload, central relays the returned HTTPS `media.discordapp.net/attachments/` proxy URL in the image-share notice. Failed uploads or responses without a usable proxy URL do not produce a notice.

### `CHAT`

**Direction:** central server → connected game servers in the channel audience

**Data fields:** `source_server_id`, `source_server_name`, `channel`, `user` (object), and `message` (string) are required. `source_platform`, `source_username`, `reply_to_nickname`, `reply_to_message`, and `mention_colors` are optional.

`source_server_id` and `source_server_name` identify the origin. The `user` object describes a Baseline identity independently of any specific chat platform. Central relays network-scope messages to every connected server and local messages only to the server whose ID matches the local channel. A receiving server displays messages from other server IDs and ignores its own echoed messages.

The `message` remains plain text within this `CHAT` frame. Discord custom emoji and supported stickers use readable inline Markdown-style markers: `[:wave:](https://cdn.discordapp.com/emojis/123456789012345678.png?size=64)` and `[[sticker_cool_dog]](https://cdn.discordapp.com/stickers/123456789012345678.png?size=256)`. Emoji names are 2–32 ASCII letters, digits, or underscores; sticker names use lowercase words separated by underscores; media IDs are 17–20 digits. Clients only render marker links from the HTTPS `cdn.discordapp.com` emoji or sticker paths with supported image extensions. When Minecraft chat sends a valid marker to Discord, emoji markers become native Discord emoji mentions and sticker markers become a readable label plus the CDN image URL. A marker escaped with a backslash, inside a code span, malformed, or using unsupported media remains ordinary text. Unsupported sticker formats use a readable `[Sticker: name]` fallback.

`mention_colors`, when present, maps display names (without the `@`) to the highest-priority role color of linked Baseline accounts in `#RRGGBB` format. Central computes this metadata from the account database; it does not change `message`. Minecraft clients color only complete matching tags, leaving email addresses, partial names, and unknown tags unchanged. Older payloads may omit `mention_colors`; the Hytale adapter currently displays the message as plain text.

Discord image and video embeds use the `[[<filename>]](<url>)` marker, with the filename displayed as the linked label and the URL used for the media preview.

For replies, `reply_to_nickname` identifies the author of the referenced message and `reply_to_message` contains a bounded text preview. Minecraft servers show `(replying to <nickname>)` in dark gray before the message and display the preview when the label is hovered. Older chat payloads without these optional fields remain valid; Hytale currently renders messages as plain text.

The `:common:protocol` module defines the shared `BaselineChatMessage` record and `BaselineProtocol.encodeChat` / `decodeChat` helpers for this frame.

### `EVENT`

**Direction:** authenticated game server → central server → connected game servers in the channel audience

**Data fields:** `source_server_id`, `source_server_name`, `channel`, `color`, and `title` are required. `icon`, `image`, and `content` are optional.

```json
{
  "version": 9,
  "type": "EVENT",
  "data": {
    "source_server_id": "survival",
    "source_server_name": "Survival",
    "channel": "survival/general",
    "color": 5614335,
    "title": "Player joined",
    "icon": null,
    "image": null,
    "content": "Alex joined the server"
  }
}
```

The central server replaces the source identity with the identity registered for that connection and routes valid events only to the channel audience, including the source. A server may publish events only to its own server-ID channel or the network channel, using the same checks as chat. `color` is a decimal RGB integer from `0` to `16777215`; `title` is 1–256 non-blank characters. `icon` and `image`, when present, must be HTTP(S) URLs up to 2,048 characters. `content`, when present, is limited to 2,000 characters. `icon` and `image` map to embed author icon and image, and `content` to the embed description. The registered server's profile picture URL is stored in the central server database for future Discord webhook delivery; it is not part of this event frame. Consumers ignore their own events; this lets each game server retain its native local announcements.

### `STATUS`

**Direction:** authenticated game server → central server

**Data fields:** `server_id`, `server_name`, `platform`, `server_started_at_millis`, `max_players`, and `players` are required in current frames. `server_started_at_millis` is the game server's Unix start timestamp in milliseconds; Central calculates elapsed uptime from it. Current servers do not send `uptime_seconds`. Central continues to accept legacy frames with `uptime_seconds`; if `server_started_at_millis` is absent, it reconstructs an approximate timestamp from the legacy value. `platform` is `minecraft` or `hytale`. Each `players` entry contains a canonical UUID string `id` and a `username` string, with optional numeric IP literal `ip_address`.

```json
{
  "version": 9,
  "type": "STATUS",
  "data": {
    "server_id": "survival",
    "server_name": "Survival",
    "platform": "minecraft",
    "server_started_at_millis": 1766400000000,
    "max_players": 20,
    "players": [
      {
        "id": "00000000-0000-0000-0000-000000000001",
        "username": "Alex",
        "ip_address": "203.0.113.42"
      }
    ]
  }
}
```

`server_id` and `platform` must match the identity authenticated by `HELLO`. `server_name` and each `username` must be 1–128 non-blank characters. `ip_address`, when present, must be a numeric IPv4 or IPv6 literal and is the peer address observed by the game server runtime; behind a proxy, this may be the proxy address unless the runtime exposes the forwarded client address. `max_players` must be a non-negative integer, and `players` must be an array. The central server stores addresses for linked-player sessions and uses the player list for initial `SYNC` snapshots and subsequent `PLAYER_PRESENCE` events; it does not broadcast `STATUS` frames or player IP addresses. All field names must use lower snake case.

## Online player presence

### `PLAYER_PRESENCE`

**Direction:** central server → connected game servers

**Data fields:** `server_id`, `platform`, `player_uuid`, `username`, and `online`

Central sends one update for each player when a server connects, reports a changed player list, or disconnects. Game servers use these transient updates for online-player state; they must not persist the directory. `server_id` identifies the connected server, `platform` is the server's authenticated identity namespace, `player_uuid` is canonical, and `online` is a boolean. Status snapshots remain server-to-central and are not broadcast directly.

### `PRIVATE_MESSAGE`

**Direction:** authenticated Minecraft server → central server

**Data fields:** `sender_uuid`, `recipient_name`, and `message`

Minecraft server commands `/tell <player> <message>` and `/whisper <player> <message>` send this request. Central resolves the sender UUID against the current player list reported by that authenticated server; the request does not supply a sender name. Recipient names are matched case-insensitively against online players on connected servers. A `player@server_id` target disambiguates duplicate names. Names must be non-blank, at most 128 characters, and contain no whitespace or control characters; messages must be 1–2,000 non-blank characters. The Hytale adapter does not implement these frames.

Central returns `PRIVATE_MESSAGE_RESULT` to the sending server for invalid senders, invalid or unavailable names, ambiguous matches, or accepted routing. A recipient is never queued for later delivery.

### `PRIVATE_MESSAGE_DELIVER`

**Direction:** central server → the connected server currently hosting the recipient

**Data fields:** `sender_uuid`, `sender_name`, `recipient_uuid`, `recipient_name`, and `message`; `source_server_name` is optional.

Central sends this frame only to the uniquely resolved recipient server and includes the sending server's registered name in `source_server_name`. The receiving Minecraft server checks that `recipient_uuid` is still online immediately before displaying the message; if the player has left, it discards the frame without storing it. The field is optional for compatibility with older senders.

### `PRIVATE_MESSAGE_RESULT`

**Direction:** central server → the authenticated sending server

**Data fields:** `sender_uuid`, nullable `recipient_name`, `status`, and `message`; nullable `recipient_uuid`, `private_message`, and `source_server_name` are optional.

`sender_uuid` identifies the player who submitted the request. For successful results, `recipient_uuid` and `private_message` identify the resolved recipient and original message; `source_server_name` contains the sending server's registered name. `status` is `sent`, `unavailable`, `ambiguous`, `invalid_target`, or `invalid_sender`. The sending Minecraft server displays the result only if that sender is still online. The optional fields preserve compatibility with older senders and receivers.

## User subscriptions

### `USER_SUBSCRIBE`

**Direction:** authenticated game server → central server

**Data fields:** `platform` (`minecraft` or `hytale`) and `player_uuid` (canonical UUID string)

Subscribes this connection to profile updates for one online player in the specified identity namespace. The connection's authenticated platform must match `platform`; the central server returns the current profile with `USER_UPDATE` and sends later `USER_UPDATE` frames only when the profile changes. Requests for offline players are ignored. Duplicate subscriptions do not create duplicate update events.

### `USER_UNSUBSCRIBE`

**Direction:** authenticated game server → central server

**Data fields:** `platform` (`minecraft` or `hytale`) and `player_uuid` (canonical UUID string)

Removes this connection's subscription for the platform/UUID pair. Central also drops subscriptions and cached profile data when the player is no longer online or the subscribing connection disconnects.

### `USER_UPDATE`

**Direction:** central server → subscribed game server

**Data fields:** `platform`, `player_uuid`, `username`, `nickname`, `role_color`, and `roles`

`platform` identifies the provider namespace, `player_uuid` is canonical, `username` is the current game username, `nickname` is a string (empty when no nickname is configured), and `role_color` uses `#RRGGBB` (`#FFFFFF` is the default). `roles` contains at most 32 effective role objects with `role_id` and optional `server_id`; an omitted or `null` server scope denotes a global role. Clients use the update for online-player identity, role-color, and role caches; the nickname and role color already present in each `CHAT` user payload remain authoritative for that message.

## Mentions

Minecraft chat clients may request bounded live suggestions while the cursor is in an `@prefix` token, including immediately after typing `@` with an empty prefix. The relay query is available only to an authenticated Minecraft server; the server proxies the client request and returns the correlated result to that client. Suggestions include offline accounts, but only accounts with a valid numeric Discord link. The existing message conversion still resolves complete case-insensitive `@name` tags against linked Baseline accounts; unmatched name-like tags and raw Discord user-mention markup are neutralized to prevent unintended pings.

### `MENTION_QUERY`

**Direction:** authenticated Minecraft server → central server

**Data fields:** `request_id` (canonical UUID) and `prefix` (0–128 characters without control characters)

Central performs a case-insensitive prefix match using the same display name used for Discord mentions: the nonblank Baseline nickname, or the linked Discord ID when no nickname exists. This request is accepted only from a currently registered authenticated server.

### `MENTION_SUGGESTIONS`

**Direction:** central server → authenticated Minecraft server

**Data fields:** `request_id` (the request UUID) and `suggestions` (up to 20 objects with `account_id`, `display_name`, and `role_color`)

Each suggestion contains the stable Baseline account UUID, display name, and highest-priority role color (`#RRGGBB`, default `#FFFFFF`); no separate Discord external-ID field or links are returned. The display name may equal the existing Discord-ID fallback when the account has no nickname. Older suggestions without `role_color` are interpreted as white. Clients correlate responses by `request_id` and discard results for superseded input. Invalid or unavailable requests do not change ordinary chat submission behavior.

### Minecraft play payloads

Fabric and NeoForge use the following namespaced custom payloads between the Minecraft client and its game server:

| Payload | Direction | Fields and limits |
| --- | --- | --- |
| `baseline:mention_query` | client → game server | `requestId` (UUID) and `prefix` (0–128 characters, no control characters) |
| `baseline:mention_suggestions` | game server → client | `requestId` (the client UUID) and up to 20 suggestions, each with `accountId` (UUID) and `displayName` (1–128 nonblank characters, no control characters) |

The game server generates a separate relay `request_id` and correlates the central response back to the originating player and client `requestId`. Clients send queries only when the connected server advertises the payload; both client and game server need a compatible Baseline mod for suggestions. The client debounces typing by 200 ms and discards results for an inactive token or superseded query. These field and result-count limits bound payload sizes; they do not transfer a user directory.

## Whitelist snapshots

### `WHITELIST_REQUEST`

- **Direction:** authenticated game server → central server
- **Data fields:** none (`{}`)

Requests a complete allowlist snapshot for the server identity established by its authenticated `HELLO`. Requests from unauthenticated connections are rejected. This frame is available for an explicit refresh; server integrations do not periodically poll.

### `WHITELIST_SYNC`

- **Direction:** central server → authenticated game server
- **Data fields:** `server_id`, `platform`, `snapshot_id`, `chunk_index`, `chunk_count`, and `players`

Each frame carries up to 40 player objects to stay within the maximum frame size even for escaped nickname text. `platform` must match the authenticated server platform. Every object contains canonical platform-specific `uuid`, nullable `nickname`, and `colour` in `#RRGGBB` format. A snapshot uses one UUID `snapshot_id`, zero-based chunk indices, and a `chunk_count` from 1 to 1,000. Empty allowlists are sent as one empty chunk. The integration applies a snapshot only after receiving every chunk, and verifies that `server_id` and `platform` match its configuration. The list includes linked game UUIDs whose account has the effective role selected by `whitelist_role_id` in the configured scope; null `whitelist_server_id` means this server plus global roles, while `"*"` means global roles only.

Central sends an initial snapshot after authenticated registration, then refreshes it when relevant role assignments, scoped Discord-role mappings, or identity links for that platform change. When a new snapshot removes an online player's UUID, the server integration removes that player.

The Minecraft mod and Hytale plugin write the latest complete profile list to their local player cache as a JSON array containing only `uuid`, `nickname`, and `colour` fields. They consult this cache only while disconnected from Baseline; while connected, each join uses the live login check below and fails closed if the check cannot be completed.

### `PLAYER_LOGIN_CHECK`

- **Direction:** authenticated game server → central server
- **Data fields:** `request_id`, `platform`, `player_uuid`, and current `username`

Sent for every join attempt when the relay is connected. `request_id` and `player_uuid` are canonical UUIDs. `platform` must match the authenticated server. Central reads the current linked account nickname, highest-priority role colour, and effective access for the configured whitelist role and scope before responding; an unlinked player or one without that role is denied when whitelist enforcement is enabled.

### `PLAYER_LOGIN_RESULT`

- **Direction:** central server → authenticated game server
- **Data fields:** `request_id`, `platform`, `player_uuid`, `username`, nullable `nickname`, `colour`, boolean `whitelisted`, and `roles`

The result echoes the request identity and provides the current platform-specific player profile and effective roles for the join. The integration updates its in-memory identity registry and, when allowed, its offline player-cache profile before permitting the player to join. The `roles` array contains at most 32 entries with a `role_id` and optional `server_id`; an omitted or `null` scope denotes a global role.

## Errors

### `ERROR`

**Direction:** central server → authenticated game server<br>
**Data fields:** `message` (string)

Reports a rejected or malformed request, such as an invalid registration, a duplicate server ID, a channel the server is not allowed to publish to, or invalid message fields. The connection may remain open so the sender can continue after a request-level error; registration errors end registration.

## Channels

- `<network_scope>/<general_channel_name>` is the network-wide general channel; the defaults are `baseline/general`.
- `<server_scope>/<general_channel_name>` is a local general channel, where `server_scope` is always the authenticated `server_id`. Each server ID has a separate local audience; there are no configurable local scope aliases.
- `local/<server-id>` is used only for local fallback display when a Minecraft server cannot reach the central service; it is not a publishable relay channel.

The central console command `say <channel> <message>` is local input, not a wire frame. It sends a `CHAT` frame as the Baseline console identity. `global`, the configured general-channel name, the network scope name, or the full network channel select network chat; a connected server ID or full local channel selects that server's audience. Unknown chat targets fall back to network chat. The `event` command uses the same targets but rejects unknown server IDs.

## Limits

The central server rejects WebSocket text frames longer than 16,384 characters. Message text is limited to 2,000 characters. Registration names are limited to 128 characters; server IDs are limited to 128 characters.
