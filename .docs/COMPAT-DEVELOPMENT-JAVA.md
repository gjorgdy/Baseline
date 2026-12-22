# Game-server Integration Development

This guide outlines how to add Baseline support for another game server. A game integration is an adapter to the existing shared runtime and Central relay; it should not reimplement the relay protocol or add game APIs to shared modules.

## Architecture and examples

Keep platform APIs in a dedicated adapter module. The adapter translates native game events and operations to the game-neutral runtime:

```mermaid
graph LR
  Game[Game server API] <--> Adapter[Platform adapter]
  Adapter <--> Runtime[:common:gameserver]
  Runtime <--> Networking[:common:networking]
  Networking <--> Protocol[:common:protocol]
  Protocol <--> Central[Central relay]
```

- `:common:protocol` defines the wire models and codecs.
- `:common:networking` owns relay connectivity and reusable transport services.
- `:common:gameserver` owns server lifecycle, relay orchestration, profile synchronization, and whitelist decisions. Its `ServerRuntime<S>` uses `ServerRuntimeHost<S>` for platform operations.
- The adapter module owns plugin/mod entrypoints, native event registration, configuration storage, game-thread scheduling, platform-specific presentation, and packaging.

Use [`hytale/server`](hytale/server/README.md) for a server-plugin example and [`minecraft/shared`](minecraft/shared/README.md), [`minecraft/fabric`](minecraft/fabric/README.md), and [`minecraft/neoforge`](minecraft/neoforge/README.md) for a shared adapter with loader-specific modules. Read the [`:common:gameserver` guide](common/gameserver/README.md), [protocol reference](.docs/PROTOCOL.md), and [synchronization guide](.docs/SYNCHRONIZATION.md) before changing behavior.

## Implementation workflow

### 1. Confirm API feasibility and release scope

Choose the game/server/API versions and supported server distributions first. Verify that the server API provides suitable hooks for:

- Plugin or mod discovery, initialization, startup, and shutdown.
- Chat interception and native server-side delivery of relayed messages and events.
- Stable player UUIDs, names, current-player enumeration, maximum-player count, and disconnect/kick operations.
- Login admission checks, preferably asynchronous; native task scheduling and player/world access from the correct thread.
- Persistent plugin configuration/data directories and a distributable plugin artifact.

Record unsupported capabilities instead of pretending they work. Client-only UI, mention completion, image uploads, or media previews need client APIs and should remain out of scope unless the target game supports them. Confirm the target API's JVM requirements and lifecycle/thread rules; do not infer them from another game integration.

### 2. Add the adapter module

Create a module named for the game and server distribution, following the existing `hytale/server` or `minecraft/*` layout. Include its Gradle path in `settings.gradle`, declare `implementation project(':common:gameserver')`, and keep the game API as a compile-time-only dependency when the loader supplies it at runtime. Keep game-specific classes out of `:common:*`; if multiple loaders share game behavior, split that behavior from loader entrypoints as Minecraft does.

Give the module a `README.md` and link it from the root [`README.md`](README.md). Document supported game/API versions, build and test commands, installation, configuration, and any required external server files. Do not commit proprietary server jars, assets, credentials, or local player data.

### 3. Implement `ServerRuntimeHost`

Create a platform host implementing `ServerRuntimeHost<YourServerType>` and delegate shared policy to one `ServerRuntime<YourServerType>` instance. The host adapts the native server to the runtime contract:

- Determine whether Baseline is enabled; load `Config`, create the disk-backed whitelist `Cache`, and adapt the platform logger.
- Implement `execute` so work from relay callbacks is dispatched using the game's required server, world, or player scheduler. Never access mutable game state from a networking callback thread when the API requires its main thread.
- Translate runtime operations into native behavior: kick a player, display relayed chat/events, refresh names when supported, deliver private messages and mention suggestions when supported, list online players, and report the maximum player count.
- Return `false` from `supportsImageUploads` unless the adapter actually implements the required server-side payload and upload path. Provide an explicit, safe no-op for other unsupported features rather than claiming support.
- Add clear Javadocs to any new interface used across module boundaries.

Use the Hytale host as a reference for mapping its player registry, data directory, and world scheduler. The Minecraft loader entrypoints show how loader callbacks can implement the same host contract.

### 4. Wire lifecycle and player events

Connect the native lifecycle to the shared runtime exactly once per server lifecycle:

1. At server starting, call `onServerStarting(server, host)` to prepare configuration and whitelist state.
2. At server started, call `onServerStarted(server, host)` to start the relay runtime.
3. Call `onServerTick(server, host, tick)` periodically. Use native ticks when available or a scheduled task otherwise; maintain a monotonically increasing tick value and cancel scheduled work at shutdown.
4. At server stopping, call `onServerStopping(server, host)` so relay and upload resources are closed and runtime state is cleared.

Map player join/leave events to status publication and presence updates, and map supported chat/events to the existing `RelayConnection` APIs. Keep Central's authenticated connection as the source of truth for server identity; do not accept a client-supplied server ID. Use the existing protocol models and connection behavior rather than constructing raw WebSocket frames in the adapter.

### 5. Integrate login, profiles, and whitelist behavior

Use the game's pre-admission hook, before the player is admitted or mutable in-world state is assumed. When the native hook permits asynchronous decisions, call `isPlayerAllowedToJoinAsync(username, playerId)` and map its future to the game's access-control result; do not block the server's main thread waiting for Central. Use the synchronous runtime method only when the target hook's threading and timeout behavior make waiting safe. Apply the server API's documented behavior for exceptional results and deny admission when an enabled whitelist cannot be verified.

Use the stable game UUID as the platform identity, not a display name. Preserve the runtime's cached fallback and revocation behavior, and use the same canonical UUID for join/leave status and profile synchronization. See [synchronization behavior](.docs/SYNCHRONIZATION.md) for the distinction between login checks, whitelist snapshots, and online profile updates.

### 6. Add Central and protocol support for a new platform

An adapter alone is not sufficient for a new game identity. **Protocol v9 currently validates `platform` as `minecraft` or `hytale`.** Before claiming end-to-end support for another game, update the protocol model/validation and reference documentation, then trace platform handling through `:central:application`, `:central:sqlite`, `:central:discord`, `:central:webpanel`, and `:central:bootstrap`.

Cover authenticated server registration and token-to-platform binding, persisted account identity lookup/linking, login/profile and whitelist decisions, and any platform-specific account-linking or administrative UI. Add or migrate storage only if the existing identity model cannot represent the new platform. Preserve the credential trust boundary: server tokens are secrets, and public deployments must use `wss://`. Coordinate protocol changes with Central and every connected integration; older protocol versions are rejected.

### 7. Test, package, and document

Add focused tests for the host's event-to-runtime translation and any new platform identity, login, and failure paths. Exercise server start/stop cleanup, chat routing, presence/status changes, game-thread dispatch, successful and denied joins, Central outages/cache behavior, and the behavior of unsupported features. Give each new unit test a unique test tag, for example `@Tag("TestID=VCS-UT-<AREA>-001")`.

From the repository root, use JDK 25 or newer to run Gradle (the Fabric Loom plugin requires it):

```powershell
.\gradlew.bat :common:protocol:test :common:networking:test :common:gameserver:test
.\gradlew.bat :yourgame:server:test :yourgame:server:build
```

Replace `:yourgame:server` with the module path. Run `.\gradlew.bat test` when the change affects shared behavior or Central. Check the resulting artifact to ensure it includes Baseline runtime dependencies as intended but does not bundle the game server API. Keep the target server installation and assets outside source control.

For a manual smoke test, run a local Central instance using the [Central setup guide](.docs/modules/central/README.md#docker-compose), register a dedicated test server and token, configure the adapter's local `config.json5`, and launch a disposable server using the target game's supported development workflow. Verify connection/authentication, chat in both directions, presence updates, login/whitelist behavior, shutdown/restart, and logs with Central unavailable. Hytale's [`runHytaleServer` instructions](hytale/server/README.md#local-development-server) are an example of keeping local server files external to the repository.

Before considering the integration complete, ensure its README is linked from the root README, protocol and feature docs reflect its real capabilities, tests/build pass, and no credentials or local server data are staged.