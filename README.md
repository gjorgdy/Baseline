> **Notice:** This project is mostly vibecoded and intended for personal use. Expect rough edges; review and test it before relying on it.

# Baseline

### One conversation across all your Minecraft servers.

Baseline is a lightweight chat relay for Minecraft communities running more than one server. Connect your Fabric and NeoForge servers to one central service, and players can talk across server boundaries without leaving the game.

Run a modded survival world, a creative build server, and a minigame hub? Keep each server's local conversation private, and let players reach everyone with a network-wide message.

**Fabric 26.3 · NeoForge 1.21.1 · UUID-based nicknames · Scoped chat and events**

## What you can do

- **Scoped chat across servers.** Network chat is shared by every connected server; local chat belongs to the server whose ID names the channel.
- **Keep server identities clear.** Messages show a short, color-coded channel label; hover it to see the full channel name.
- **Choose the right audience.** Prefix a message with `!` to send it to the network-wide general channel. The exclamation mark is removed from the message.
- **Give players recognizable names.** Configure nicknames by UUID, so a player's identity stays consistent even if their Minecraft username changes. Nicknames flow through server chat and identity-sensitive features.
- **Keep signed books in sync.** Baseline-tagged books can refresh their author display when seen in an inventory or container, picked up, or when their author's nickname changes. Existing untagged books are left alone.
- **Stay informed when the relay is down.** Players can still talk locally; those messages get a red offline label and a one-time notice that they weren't relayed.
- **Send announcements from the console.** Use `say <channel> <message>` to post as Baseline. Unknown chat targets safely fall back to the network scope.
- **Test event announcements from the console.** Use `event help` for sample join, leave, death, and advancement events. Target `global` or a connected server ID, for example `event advancement survival Alex Stone Age`.
- **Relay server events.** Player joins, leaves, deaths, and earned advancements are sent with an RGB color, player avatar, and structured advancement details for Discord embeds.
- **Preview chat media.** Client installs render compact previews beneath chat messages for PNG, JPEG, GIF, BMP, and H.264 MP4 links; MP4 previews animate sampled frames. A message containing only a media URL displays its preview in place of the URL.

## Good fits

- A community with separate **survival, creative, and event** servers that still wants one shared conversation.
- A **network or friend group** where announcements should reach players wherever they are online.
- A modded setup where **UUID-based nicknames** are more useful than account names for roleplay or community identity.
- A small self-hosted server group that wants **simple chat relay infrastructure** rather than a full proxy migration.

## Quick start

### Requirements

- JDK 25 or newer to build and run the central service.
- Java 25 or newer to run Minecraft 26.3.
- Review and accept Minecraft's EULA before starting a development server.

### Build

From the repository root:

```powershell
.\gradlew.bat build
```

Artifacts:

- Fabric 26.3: `minecraft\fabric\build\libs\baseline-fabric-0.1.0.jar`
- NeoForge 1.21.1: `minecraft\neoforge\build\libs\baseline-neoforge-0.1.0.jar`

The loader jars target different Minecraft versions and are **not interchangeable**.

The Fabric 26.3 Loom plugin requires Gradle to run on Java 25 or newer. In IntelliJ IDEA, set **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JVM** to JDK 25+. This project sets its IntelliJ Gradle JVM and project SDK to JDK 25; install/register a JDK 25 SDK if IDEA cannot resolve that project SDK name.

### Baseline accounts

The central service stores Baseline accounts in `data/baseline.sqlite` (relative to its working directory). The SQLite schema uses `users`, `user_links`, `user_roles`, `roles`, and `servers`. Every user has a unique UUID; Minecraft and Discord identities can each link to one user and cannot be shared between users. Register a server before defining its server-scoped roles; global roles use a nullable server scope (`*` in the CLI) and apply on every server. Role definitions include a display name of up to 100 characters, an optional `#RRGGBB` color (white by default), and an integer priority. The highest-priority assigned role controls the linked player's Minecraft name color.

This version changes the SQLite role schema and does not migrate existing databases. Before upgrading, stop the relay and remove `data/baseline.sqlite` (and its `-wal`/`-shm` sidecars) or the configured database file; the next launch creates a clean database. Existing account and role data in that database will be lost.

Manage accounts from the central service console with `account <command>`, or from a separate local terminal while the relay is running:

Run `stats` in the central console to display the number of distinct Discord-linked Baseline accounts, mapped Discord channels and roles, and parent-role relationships.

```powershell
account create
account server register fabric-server Fabric Server https://example.com/fabric-server.png
account role define fabric-server whitelist Whitelist #22CC88 10
account link <account-id> minecraft <minecraft-uuid>
account role grant <account-id> fabric-server whitelist
account show <account-id>
```

Server registration prints a one-time token; copy it to `server_token` in the Minecraft server's `config/baseline.json` before starting that server. Every Minecraft server must be registered and present its matching token before it can connect. After upgrading an existing installation, run `account server token <server_id>` for each previously registered server and update its config before reconnecting; older records have no token. Treat the token as a secret; `account server token <server_id>` rotates it and invalidates the previous value. Use `account role define * whitelist Whitelist` and `account role grant <account-id> * whitelist` instead when the role should allow joining every Baseline server. The `*` scope is reserved for global roles and cannot be confused with a valid server ID. A server-specific `whitelist` role only allows joining that server; set `whitelist_enabled` to `true` to enforce it.

Both Minecraft mods check the player's Minecraft UUID before login. The authenticated relay refreshes the allowlist every 30 seconds; the mod keeps a server-bound, HMAC-signed snapshot in `config/baseline-whitelist.json` and may use it for up to one hour while the relay is unreachable. A missing, tampered, wrong-server, or expired cache denies new joins. A disconnected server therefore honors last-known access during the bounded cache lifetime, then fails closed. Whitelisting is opt-in and does not affect servers unless `whitelist_enabled` is enabled.

Or run account commands through the central program's main entry point:

```powershell
.\gradlew.bat :central:run --args="account create"
.\gradlew.bat :central:run --args="account server register fabric-server Fabric Server https://example.com/fabric-server.png"
.\gradlew.bat :central:run --args="account role define fabric-server whitelist Whitelist #22CC88 10"
.\gradlew.bat :central:run --args="account link <account-id> minecraft <minecraft-uuid>"
.\gradlew.bat :central:run --args="account link <account-id> discord <discord-user-id>"
.\gradlew.bat :central:run --args="account nickname <account-id> Example Name"
.\gradlew.bat :central:run --args="account role grant <account-id> fabric-server whitelist"
.\gradlew.bat :central:run --args="account show <account-id>"
```

Use `account help` in the central console or `.\gradlew.bat :central:run --args="account help"` for all commands. Role definitions accept an optional color and priority; higher priority numbers take precedence, and omitted priorities default to `0`. Merge two accounts with `merge <account-id> <account-id>`; the oldest account ID is retained, links and roles are combined, and its nickname takes precedence (the other nickname is used if the oldest has none). Account changes are stored transactionally. Account management is intended for trusted local operators; it has no remote admin authentication.

### Discord integration

The central service can optionally run a Discord bot in one guild. Copy `example.env` to `.env`, then set `DISCORD_ENABLED=true`, the bot token, the guild ID, and a comma-separated allowlist of Discord admin user IDs. Set `DISCORD_LOG_CHANNEL_ID` optionally to receive synchronization-failure warnings. Set `DISCORD_STATUS_CATEGORY_ID` to a category ID to create unjoinable voice channels for every registered Baseline server; their names show online/offline state, and their voice statuses show uptime and connected/max player counts. The bot needs Manage Channels and permission to view the category. Environment variables override values in `.env`. Never commit `.env`; it is ignored by Git. Alternatively, start with `--discord-enabled` or `--no-discord` to override `DISCORD_ENABLED`.

Invite the bot with the `bot` and `applications.commands` scopes. Enable the **Message Content Intent** and **Server Members Intent** for the bot in the Discord Developer Portal. Grant it View Channel and Manage Webhooks for mapped channels (webhooks send chat and event messages), plus Manage Roles and Manage Nicknames for role/nickname synchronization. Nickname changes made to linked members in Discord are stored on their Baseline account; the bot scans guild members at startup to catch missed updates. Place the bot's highest role above every mapped role. The central server prints explicit warnings when mapped channels or roles are missing, inaccessible, or above the bot in the role hierarchy.

The allowlisted admins can run these guild slash commands:

- `/stats` shows the same four totals in a compact embed. The linked-account count includes distinct Baseline accounts with a Discord identity.
- `/baseline channel link baseline-channel discord-channel` maps a Baseline channel such as `baseline/general` or `survival/general` to a Discord text channel. The channel must use the configured general name and be either the network channel or a registered server's local channel. It creates a dedicated webhook for outbound messages; the webhook token is stored with the mapping in SQLite, so protect access to the database.
- `/<server-name> channel link discord-channel` maps that registered Baseline server's local channel to a Discord text channel. The server command root is its display name normalized to lowercase kebab case; duplicate names receive a numeric suffix. For example, a server displayed as `Survival` uses `/survival channel link`.
- `/baseline channel unlink baseline-channel` removes that Baseline channel mapping.
- `/<server-name> channel unlink` removes that server's local channel mapping.
- `/baseline channel list` lists all channel mappings; `/<server-name> channel list` shows only that server's local mapping.
- `/baseline role link baseline-role discord-role` maps a Baseline role such as `survival/moderator` to a Discord role; use `*/member` for a global role. If the Baseline role does not exist, it is created using the Discord role's name and color. Mapped Baseline role names and colors are refreshed from Discord at bot startup; Baseline role assignments are synchronized to Discord when an account or mapping changes and when the bot starts. When a linked Discord user receives a mapped role, the corresponding Baseline role is granted; removing the Discord role does not revoke the Baseline assignment. Discord roles are guild-wide, so a mapped role must not be used to distinguish server-only access in Discord.
- `/baseline role unlink baseline-role` removes a role mapping; `/baseline role parent child-role parent-role` assigns a parent role, and `/baseline role parent-unlink child-role` removes it.
- `/baseline account link discord-user minecraft-uuid` links the Discord user and Minecraft UUID to one Baseline account; `/baseline account link-username discord-user minecraft-username` resolves the Minecraft UUID from the username first. Both create the Baseline account if neither identity is linked yet, and conflicting links to different Baseline accounts are rejected. `/baseline account unlink discord-user` removes only the Discord identity link.

The `baseline-channel` argument suggests the network channel and each registered server's local channel. Baseline role arguments suggest defined global and server-scoped roles; they remain free-form so `/baseline role link` can create a new role.

Mapped chat is relayed in both directions. Baseline chat is sent through the channel's webhook using the Baseline sender's display name. Image and MP4 attachments, along with direct GIF/MP4 media URLs from Discord-generated GIF embeds, are relayed as `[[embed_0]](URL)` links, numbered from `embed_0` when several media items are included; only URLs with a supported file extension before any query string are treated as media, and original attachment URLs retain Discord's signed query parameters. Client mods keep other links clickable and fetch their Open Graph title, site name, description, and image for a chat preview, displayed in a bordered card with a cropped banner image when available. Preview requests and image downloads are bounded and asynchronous. Client mods also hide media markers and render attachment previews, including animated GIF and sampled H.264 MP4 previews. Join, leave, and death events use a compact colored embed with the player's avatar; advancement embeds include the player avatar, advancement title and description, and the advancement item's thumbnail when it is a vanilla item. Server start and close events include Discord-relative timestamps. Linked Discord users are resolved to their Baseline account; messages from unlinked Discord users still relay under their Discord identity without creating an account. Baseline account nickname changes synchronize to the linked Discord member. These commands are only available to IDs in `DISCORD_ADMIN_USER_IDS`.

Discord Markdown in relayed Minecraft chat supports bold, italic, underline, strikethrough, spoilers, headings, subtext, block quotes, lists, inline and fenced code, and clickable HTTP(S) links, including masked links.

Nicknames are managed through account records and apply to linked Minecraft identities. Use `--database <path>` to select the SQLite database.

The central relay uses `<scope>/<general-name>` channel IDs. Configure the only shared, network-wide scope with `--channel-prefix <name>` (default `baseline`) and the general channel suffix with `--general-channel-name <name>` (default `general`); both use lowercase kebab case. Every server's local scope is its `server_id`, so `survival` uses `survival/general` and `creative` uses `creative/general`. These local channels are private to their respective servers; all connected servers can use the central channel, such as `baseline/general`.

### Start the central relay

In one terminal:

```powershell
.\gradlew.bat :central:run --args="--host 127.0.0.1 --port 25579 --channel-prefix community --general-channel-name all"
```

The first launch creates the SQLite database if it is missing. The relay listens for WebSocket connections on `127.0.0.1:25579` by default. When Caddy is on the same machine, keep it bound to loopback and proxy the WebSocket path:

```caddyfile
chat.example.com {
    reverse_proxy /baseline* 127.0.0.1:25579
}
```

Caddy handles HTTPS and the WebSocket upgrade. Point Minecraft servers at the public WSS URL, for example `wss://chat.example.com/baseline`. For a direct local connection, use `ws://127.0.0.1:25579/baseline`.

### Configure Minecraft servers

On first startup, Baseline creates `config/baseline.json` in the Minecraft server directory. Edit it while the server is stopped. Each server needs its own unique `server_id`, using lowercase letters and numbers with single hyphens, such as `creative` or `survival-2`.

Example for a Fabric server:

```json
{
  "url": "ws://127.0.0.1:25579/baseline",
  "server_id": "survival",
  "server_name": "Survival",
  "profile_picture_url": "https://example.com/survival.png",
  "channel_label": "S",
  "channel_color": "#55AAFF",
  "join_event_color": "#55FF55",
  "leave_event_color": "#FFAA00",
  "death_event_color": "#FF5555",
  "advancement_event_color": "#AA55FF",
  "server_token": "paste-the-token-printed-by-server-register-here",
  "whitelist_enabled": true
}
```

Keep the default `ws://127.0.0.1:25579/baseline` URL for local development when the central relay is on the same machine. For a Caddy deployment, change `url` to `wss://chat.example.com/baseline`. Register the server in the central console with `account server register <server_id> <display_name> [profile_picture_url]` and paste its printed token into `server_token`; the token is mandatory for every connection. `profile_picture_url` is an optional HTTP(S) image URL saved in the registered server record for future Discord webhook use. Set the four event colors independently using `#RRGGBB`; they control join, leave, death, and advancement event titles. Missing event-color keys in existing configs use the defaults shown above. NeoForge creates the same client config with NeoForge-specific default ID, name, and label. `whitelist_enabled` defaults to `false` for existing and new configs.

**Fabric 26.3:**

```powershell
.\gradlew.bat :minecraft:fabric:runServer
```

**NeoForge 1.21.1:**

```powershell
.\gradlew.bat :minecraft:neoforge:runServer
```

The first development-server launch creates `eula.txt`. Set `eula=true` only after reviewing and accepting the EULA, then launch again.

Install the matching built mod jar on a dedicated server, or use the Gradle development tasks above. To show chat media and link previews, also install the matching jar on each client. Clients download public HTTP(S) image links and H.264 MP4 attachments directly only when their URL path ends in a supported media extension; other links stay clickable and receive a preview when the site provides Open Graph metadata. Preview requests and image downloads are bounded and asynchronous. Image previews are limited to 8 MiB downloads and resized before display. Media URLs must still be accessible: deleted Discord attachments and expired signed links cannot be previewed, so copy a fresh URL and keep its query parameters. For dedicated servers, edit `config/baseline.json` in the Minecraft server directory. Restart after changing the file.

### Test clients with a Minecraft account

The Fabric development client includes DevAuth Neo for Microsoft sign-in:

```powershell
.\gradlew.bat :minecraft:fabric:runClient
```

On the first launch, DevAuth prompts you to sign in through its embedded browser. It saves authentication data under `%USERPROFILE%\.dev-auth-neo` for subsequent launches. Remove that folder to clear DevAuth's saved accounts. This dependency is development-only and is not included in the published mod jar. DevAuth Neo is Fabric-only, so the NeoForge development client remains offline; use the official Minecraft Launcher to test NeoForge with an account.

Build both mod jars:

```powershell
.\gradlew.bat :minecraft:fabric:jar :minecraft:neoforge:jar
```

Install Fabric Loader 26.3 and NeoForge 1.21.1, then create two installations in the official launcher and set their Game Directory to separate folders, for example `%APPDATA%\.minecraft\baseline-fabric-26.3` and `%APPDATA%\.minecraft\baseline-neoforge-1.21.1`. Copy the matching jar into each directory's `mods` folder. For the Fabric installation, also install DevAuth Neo from Maven Central so the client can authenticate:

```powershell
$fabricMods = Join-Path $env:APPDATA '.minecraft\baseline-fabric-26.3\mods'
$neoforgeMods = Join-Path $env:APPDATA '.minecraft\baseline-neoforge-1.21.1\mods'
New-Item -ItemType Directory -Force $fabricMods, $neoforgeMods | Out-Null
Copy-Item 'minecraft\fabric\build\libs\baseline-fabric-0.1.0.jar' $fabricMods
Copy-Item 'minecraft\neoforge\build\libs\baseline-neoforge-0.1.0.jar' $neoforgeMods
Invoke-WebRequest 'https://repo.maven.apache.org/maven2/net/litetex/mcm/dev-auth-neo/1.2.1/dev-auth-neo-1.2.1.jar' `
  -OutFile (Join-Path $fabricMods 'dev-auth-neo-1.2.1.jar')
```

Sign in to your Microsoft account in the launcher and start the matching installation. For LAN/multiplayer testing, join a server running the same loader and Minecraft version. NeoForge's Gradle `runClient` remains available for local development without an authenticated account.

### Command-line client

Run the optional console client with:

```powershell
.\gradlew.bat :central:cli
```

It creates `config/baseline-client.json` in the repository root with the localhost URL and default identity if the file is missing. Available commands are `/help`, `/say <message>`, `/global <message>`, and `/quit`. Plain text sends to the client's `server_id` local channel; prefix it with `!` to send to the network scope. Give the CLI a unique `server_id` in its config if it is running alongside another client using the default ID.

## How chat works

- Normal messages go to `<server-id>/<general-name>` (for example, `survival/general`).
- Messages beginning with `!` go to the network-wide `<channel-prefix>/<general-name>` channel (default: `baseline/general`).
- Central validates that a server can publish only to its own server-ID channel or the network channel, and sends chat, event, and image-share messages only to connected servers in that channel's audience.
- The central console can send `say <channel> <message>` (or `/say ...`) as **Baseline**. Use `global`, the configured general-channel name, the network scope name, a connected server ID, or a full channel name. An unknown chat target goes to network chat.
- Each server displays a short channel label; hover it to see the full channel. Its own server-ID channel uses the configured local label/color, while other server channels derive their label/color from the server ID and network chat is cyan.
- Player join/leave/death/advancement events use the source server's local channel and are shown only to that server. The source server keeps Minecraft's native local announcements without displaying a duplicate.
- If the relay connection is unavailable, the server continues with local chat under a red `[/]` label. Local messages are not delivered to other servers.

## Project layout

- [Core](core/README.md) — shared protocol, channel utilities, and chat/event message models.
- [Client](client/README.md) — shared relay connection, nickname registry, chat dispatch, and bounded image/video preview downloading.
- [Central](central/README.md) — WebSocket relay, account persistence, console announcements, and a small console client.
- [Discord](discord/README.md) — optional JDA bot module for Discord commands, mapped chat, and account role/nickname synchronization.
- [Minecraft Shared](minecraft/shared/README.md) — platform-neutral Minecraft server lifecycle and relay runtime shared by both loaders.
- [Minecraft Fabric](minecraft/fabric/README.md) — Fabric 26.3 server and client mod.
- [Minecraft NeoForge](minecraft/neoforge/README.md) — NeoForge 1.21.1 server and client mod.

The Fabric and NeoForge modules adapt their respective server APIs to the shared relay. Their client-side chat integration uses the shared media-link handling to display previews.

## Protocol and limitations

See [PROTOCOL.md](PROTOCOL.md) for wire-message formats, directions, fields, and validation rules.

Every Minecraft server must be registered with a token to authenticate its connection. WSS encrypts traffic between clients and Caddy, but the Caddy-to-relay connection is plain WebSocket; keep the relay bound to loopback or use a trusted network. Account-management console commands still have no remote authentication.
