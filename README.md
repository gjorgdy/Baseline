> **Notice:** This project is mostly vibecoded and intended for personal use. Expect rough edges; review and test it before relying on it.

# Baseline

### One conversation across your Minecraft servers

Baseline is a self-hosted chat relay for Minecraft communities. Connect Fabric 26.3 and NeoForge 1.21.1 servers to one central service to share chat and server events while keeping each server's local chat separate.

## Use cases

- Share announcements across survival, creative, and event servers without merging their local chats.
- Give a small server network or friend group one place to talk in-game.
- Optionally connect Discord, and use UUID-based nicknames to keep player identities consistent.

## Development

Baseline is also an experiment in agentic and vibe coding: development is iterative and uses coding agents to explore and implement changes. Treat generated changes as drafts—review them, run the available checks, and test in-game before relying on them.

### Dependency health

Dependency and plugin versions are centralized in `gradle/libs.versions.toml`. Run `.\gradlew.bat dependencyHealth` from the repository root to report available updates across all modules; GitHub Actions runs this check weekly and on demand.

Pull requests run the test suites for all eight modules, compile the JMH benchmark sources, and build both Fabric and NeoForge. CodeQL scans Java/Kotlin on pull requests and weekly; dependency review checks pull-request dependency changes, Dependabot proposes weekly Gradle/npm/GitHub Actions updates, and CI checks changed-file whitespace with `git diff --check`.

Run the chat/media and relay-throughput benchmarks with `.\gradlew.bat :client:jmh :central:jmh`. Results are written to `client/build/results/jmh/` and `central/build/results/jmh/`; throughput numbers are environment-specific and should be compared only on like-for-like machines.

## Quick start

### Requirements

- JDK 25 or newer to run Gradle from the repository root; the Fabric Loom plugin requires JVM 25 even for a module-specific build. Shared and server modules target Java 21, while the Fabric adapter targets Java 25.
- Runtime requirements depend on the target: Fabric 26.3 uses Java 25, while the central service and NeoForge 1.21.1 target Java 21.
- Review and accept Minecraft's EULA before running a development server.

### Build

From the repository root, build the project:

```powershell
.\gradlew.bat build
```

### Run a local network

1. Start the central relay:

   Configure the required `ADMIN_OIDC_*` variables first; central fails startup if OIDC settings or the allowed-group list are missing. A native run reads these settings from the root `.env` file; see [Central's Pocket ID setup](central/README.md#pocket-id-oidc) for native and Compose testing.

   ```powershell
   .\gradlew.bat :central:run
   ```

   By default, it listens locally at `ws://127.0.0.1:25579/baseline`. Set the WebSocket path in the admin panel Settings tab; use `/` for the root path. Each Minecraft server's `central_server.url` must use the same path.

2. In the relay console, register each Minecraft server and copy its one-time token:

   ```text
   account server register survival Survival
   ```

3. Start the Fabric or NeoForge development server once to create `eula.txt` and `config/baseline/config.json5`. If the EULA has not been accepted, the server stops; review it and set `eula=true` only after accepting. While the server is stopped, set the registration token as `central_server.access_token`; the token determines the registered server identity, so no server ID is configured. Keep the default `central_server.url` when the relay is on the same machine.

   The JSON5 config also supports `this_server.display_name`, `this_server.label`, `this_server.color`, and `this_server.profile_picture_url`; event embed colors under `events.join_color`, `events.leave_color`, `events.death_color`, and `events.advancement_color` (defaulting to `#55FF55`, `#FF5555`, `#AA0000`, and `#AA55FF` respectively). Server start and stop announcements use cyan (`#00FFFF`) and dark gray (`#555555`); role-based joins use `whitelist.enabled`, `whitelist.role_id`, and `whitelist.server_id`; server-side messages use `language`. The language section can override whitelist login denial/revocation, chat and image upload errors, and private-message status text; `message_send_failed` and `image_share_failed` accept a `{reason}` placeholder. A null whitelist `server_id` checks this server's scope plus global roles, `"*"` checks only global roles, and an explicit server ID checks that scope plus global roles. Player profiles are cached in `config/baseline/player_cache.json`.

   Fabric 26.3:

   ```powershell
   .\gradlew.bat :minecraft:fabric:runServer
   ```

   NeoForge 1.21.1:

   ```powershell
   .\gradlew.bat :minecraft:neoforge:runServer
   ```

4. Start the Minecraft server again. Install the matching mod on clients too for colored nametags, event-message styling, image pasting, rich media previews, and `@` mention autocomplete. Mention suggestions require a compatible Baseline mod on both the client and the connected game server; without it, ordinary chat continues to work without autocomplete.

In-game, regular messages stay on their server; prefix a message with `!` to send it to the shared network chat. For complete configuration, account, and Discord instructions, see the module guides below.

For remote deployments, use `wss://` through a TLS reverse proxy and keep the proxy-to-relay connection on a trusted network. Server tokens are required; central account-management commands have no remote authentication.

The central server also starts its OIDC-protected admin panel at `http://127.0.0.1:25580` by default. Normal runs bind only to loopback; configure its port with `--admin-port <port>`. Docker Compose publishes the panel on host loopback at `http://127.0.0.1` (host port 80 by default; set `WEB_ADMIN_PORT` in `.env` to change it) and publishes the relay on host port 25579 by default (`WEBSOCKET_PORT`). Pocket ID is available as an opt-in Compose test service (`docker compose --profile oidc-test up -d pocket-id`); see [Central's Pocket ID setup](central/README.md#pocket-id-oidc). For a public hostname, set the exact HTTPS callback URI and issuer, keep the backend reachable only through a trusted TLS reverse proxy, and preserve the original `Host` and `Origin` headers. The panel validates OIDC sessions itself; a proxy can add another authentication layer but does not replace the required OIDC configuration.

## Module guides

- [Core](core/README.md) — protocol types and shared chat utilities.
- [Client](client/README.md) — relay connection, chat dispatch, and media previews.
- [Central](central/README.md) — relay service, accounts, and console commands.
- [Discord](discord/README.md) — optional Discord bot and integrations.
- [Web Admin](web-admin/README.md) — central management panel, normally bound to loopback.
- [Minecraft Shared](minecraft/shared/README.md) — shared Minecraft runtime.
- [Minecraft Fabric](minecraft/fabric/README.md) — Fabric 26.3 mod.
- [Minecraft NeoForge](minecraft/neoforge/README.md) — NeoForge 1.21.1 mod.
- [Vanilla-client compatibility](minecraft/COMPATIBILITY.md) — version matrix and local join-check procedure.

See [DIAGRAMS.md](DIAGRAMS.md) for architecture diagrams and the project's historical source-size timeline.

## Protocol

See [PROTOCOL.md](PROTOCOL.md) for wire-message formats, directions, fields, and validation rules.

## Mod API

See [API.md](API.md) for the public Minecraft API, Maven Local coordinates, and integration examples.
