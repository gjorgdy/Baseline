# Baseline wire protocol

Baseline uses a newline-delimited UTF-8 text protocol over a TCP connection. Each frame is one line, with fields separated by literal tab characters (`\t`). The first field is the frame type.

Except where noted, every field after the frame type is encoded independently as URL-safe Base64 of its UTF-8 bytes, without `=` padding. The frame type is always literal ASCII. Decoders must split on tabs while preserving empty trailing fields.

There is currently no protocol-version negotiation, authentication, or encryption. Use the service only on a trusted network.

## Connection and registration

### `HELLO`

**Direction:** Minecraft server/client → central server  
**Fields:** `HELLO <server-id> <server-name>`

The server ID and name are Base64-encoded fields:

```text
HELLO<TAB>base64url(server-id)<TAB>base64url(server-name)
```

The server ID must be 1–128 characters and match `[a-z0-9]+(?:-[a-z0-9]+)*`. The server name must be 1–128 non-blank characters. A server ID must not already be connected.

### `WELCOME`

**Direction:** central server → Minecraft server/client  
**Fields:** none

The literal line `WELCOME` indicates registration succeeded. Any other first response is treated as a failed registration.

After `WELCOME`, the central server sends the initial nickname snapshot (`NICK` frames), followed by `NICK_END`.

### `QUIT`

**Direction:** Minecraft server/client → central server  
**Fields:** none

The literal line `QUIT` requests a clean disconnect. Closing the TCP connection also disconnects.

## Chat

### `MESSAGE`

**Direction:** Minecraft server/client → central server  
**Fields:** `MESSAGE <channel> <player-uuid> <player-name> <text>`

Every field after `MESSAGE` is Base64-encoded:

```text
MESSAGE<TAB>base64url(channel)<TAB>base64url(player-uuid)<TAB>base64url(player-name)<TAB>base64url(text)
```

The UUID must be canonical. The player name must be 1–128 non-blank characters. Text must be 1–2000 non-blank characters. A server may send only to its own `baseline/<server-id>` channel or to `baseline/global`.

### `CHAT`

**Direction:** central server → all connected Minecraft servers/clients  
**Fields:** `CHAT <source-server-id> <source-server-name> <channel> <player-uuid> <player-name> <text>`

All six fields after `CHAT` are Base64-encoded:

```text
CHAT<TAB>base64url(source-server-id)<TAB>base64url(source-server-name)<TAB>base64url(channel)<TAB>base64url(player-uuid)<TAB>base64url(player-name)<TAB>base64url(text)
```

The central server resolves the player name from its UUID-keyed nickname store before broadcasting. `source-server-id` and `source-server-name` identify the origin. A receiving Minecraft server displays messages from other server IDs and ignores its own echoed messages.

The `:core` module defines the shared `BaselineChatMessage` record and `BaselineProtocol.encodeChat` / `decodeChat` helpers for this frame.

## Nicknames

### `NICK_REQUEST`

**Direction:** Minecraft server/client → central server  
**Fields:** `NICK_REQUEST <player-uuid>`

```text
NICK_REQUEST<TAB>base64url(player-uuid)
```

Requests the current nickname mapping for one player UUID. The central server responds with a `NICK` frame. An empty nickname means that no nickname is configured for that UUID.

### `NICK`

**Direction:** central server → Minecraft server/client  
**Fields:** `NICK <player-uuid> <nickname>`

```text
NICK<TAB>base64url(player-uuid)<TAB>base64url(nickname)
```

An empty nickname removes any current mapping. During initial synchronization, the central server sends one `NICK` frame for each configured mapping. After all snapshot entries, it sends `NICK_END`. Later `NICK` frames are sent in response to `NICK_REQUEST`.

The nickname file accepts names of 1–32 characters, using letters, numbers, underscores, and spaces; leading and trailing spaces are disallowed.

### `NICK_END`

**Direction:** central server → Minecraft server/client  
**Fields:** none

The literal line `NICK_END` terminates the initial nickname snapshot. Minecraft servers finish reading the snapshot before marking their relay connection ready.

## Errors

### `ERROR`

**Direction:** central server → Minecraft server/client  
**Fields:** `ERROR <description>`

```text
ERROR<TAB>base64url(description)
```

Reports a rejected or malformed request, such as an invalid registration, a duplicate server ID, a channel the server is not allowed to publish to, or invalid message fields. The connection may remain open so the sender can continue after a request-level error; registration errors end registration.

## Channels

- `baseline/global` is the shared global channel.
- `baseline/<server-id>` is the channel assigned to a connected server.
- `local/<server-id>` is used only for local fallback display when a Minecraft server cannot reach the central service; it is not a publishable relay channel.

The central console command `say <channel> <message>` is local input, not a wire frame. It broadcasts a `CHAT` frame as the Baseline console identity. `global` and `baseline/global` select global; a connected server ID or `baseline/<server-id>` selects that server's channel. Invalid or disconnected channel names fall back to global.

## Limits

The central server rejects protocol lines longer than 16,384 characters. Message text is limited to 2,000 characters. Registration names are limited to 128 characters; server IDs are limited to 128 characters.
