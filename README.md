# Baseline

> **Notice:** This project is largely developed with AI and intended for the author's own Discord and game servers. Expect rough edges; review and test it before relying on it.

Baseline connects a Discord server with Minecraft and Hytale game servers. It synchronizes nicknames, roles (including colors), and chat so players can keep consistent identities across servers.

Designed for a single Discord server and a handful of game servers, Baseline targets small to medium-sized communities. It is not intended for large-scale deployments.

## Quick start

### Requirements

- **Build:** JDK 25 or newer. Fabric Loom requires JVM 25 even for module-specific builds.
- **Runtime:** Java 21 for Central, common libraries, Minecraft shared, and NeoForge; Java 25 for Fabric (Minecraft 26.3) and Hytale 0.8.3.
- **Deployment:** Docker with Compose for the quick-start Central service.
- Review and accept Minecraft's EULA before running a development server.

### Build

From the repository root, run:

```powershell
.\gradlew.bat build
```

### Releases

The root `gradle.properties` `version` is the shared SemVer value for all modules and release artifacts. To publish a release, increment it, update [`CHANGELOG.md`](CHANGELOG.md), and push the change to `master`; the release workflow runs the module tests and builds the standalone Central, Fabric, NeoForge, and Hytale JARs before publishing GitHub Release `v<version>` and the Central image to `ghcr.io/<owner>/<repository>:<version>` and `:latest`. Releases include the initial changelog as their release notes. To build the Central standalone JAR locally, run `.\gradlew.bat :central:bootstrap:releaseJar`; the output is `central/bootstrap/build/libs/baseline-central-<version>.jar`.

### Set up the network

1. **Start Central.** If `.env` does not exist, create it with `Copy-Item example.env .env`. Then start the services:

   ```powershell
   docker compose up --build -d
   ```

   The relay is available at `ws://<central-host>:25579/baseline` by default. Set `WEBSOCKET_PATH`, `CENTRAL_SERVER_NAME`, or `CENTRAL_SERVER_ID` in `.env` to override the corresponding settings-panel values; omit an individual variable to manage that setting in the panel. The Central Server ID is the namespace used to identify global roles and channels. Without OIDC, the admin panel accepts loopback connections only. In Compose, its published host port also defaults to loopback; configure OIDC and set `WEB_ADMIN_PUBLISH_ADDRESS=0.0.0.0` in `.env` to allow network access. For internet-facing access, use a trusted HTTPS reverse proxy and firewall the backend port. See [Central's Docker Compose guide](.docs/modules/central/README.md#docker-compose) and [OIDC setup](.docs/modules/central/README.md#pocket-id-oidc).

2. **Install the integration.** For Minecraft, install the matching Fabric or NeoForge mod. For Hytale, place the released `baseline-hytale-server-<version>.jar` in the server's mods directory. Start each game server once to create its configuration.

3. **Register the game server.** In the Central console, run `account server register <server-id> <display-name>`, for example `account server register survival Survival`, or register it in the admin panel. Save the generated access token.

4. **Connect the integration.** In the integration's `config.json5`, set `central_server.url` to a relay URL reachable from the game server and `central_server.access_token` to the saved token. Hytale creates this file in its plugin data directory; Minecraft uses `config/baseline/config.json5`. Restart the game server.

5. **Optionally configure Discord.** Set `DISCORD_*` values in `.env`, or use the admin panel for fields not assigned there. Environment-managed fields are read-only in the panel. Invite the bot to your Discord server, then use `/baseline channel link` or `/server channel link` to map channels and `/baseline role link` to map roles.

### Set up whitelist roles

1. In the integration's `config.json5`, leave `whitelist.enabled` set to `true` and `whitelist.role_id` set to `whitelist` (the defaults). When the game server connects, Central creates its whitelist role, such as `survival/whitelist`.
2. In Discord, run `/baseline role link` to map that Baseline role to the Discord role that should grant access.
3. Link each player's accounts with `/baseline account link-username` for Minecraft or `/baseline account link-hytale` with the Hytale player's UUID. Give the linked Discord user the mapped role; Baseline syncs it to the matching game's whitelist.

## Development

### Hytale

Build the plugin from the repository root:

```powershell
.\gradlew.bat :hytale:server:build
```

For local development, create `hytale/run/.env` with the paths to your installed Hytale server and assets:

```dotenv
HYTALE_SERVER_JAR=C:\path\to\HytaleServer.jar
HYTALE_ASSETS_ZIP=C:\path\to\Assets.zip
```

Then start the development server:

```powershell
.\gradlew.bat :hytale:server:runHytaleServer
```

Gradle properties (`-PhytaleServerJar=...` and `-PhytaleAssetsZip=...`) or process environment variables override the `.env` values. See the [Hytale server guide](hytale/server/README.md) for plugin setup and development details.

## Modules

These are the 13 implementation modules declared in `settings.gradle`. Gradle also creates the grouping projects `:common`, `:central`, `:minecraft`, and `:hytale`; those parents do not contain module implementations.

| Module | Responsibility |
| --- | --- |
| [`:common:protocol`](common/protocol/README.md) | Platform-neutral protocol models, codecs, and validation. |
| [`:common:networking`](common/networking/README.md) | Relay connection, configuration, profile/whitelist caches, and transport services. |
| [`:common:client`](common/client/README.md) | Client chat presentation, mentions, image/link previews, and clipboard image preparation. |
| [`:common:gameserver`](common/gameserver/README.md) | Game-neutral server lifecycle, relay orchestration, profiles, and whitelists. |
| [`:central:application`](central/application/README.md) | Central use cases, domain services, and application-owned ports. |
| [`:central:sqlite`](central/sqlite/README.md) | SQLite schema and persistence adapters. |
| [`:central:discord`](central/discord/README.md) | Optional Discord chat, account, role, and webhook adapter. |
| [`:central:webpanel`](central/webpanel/README.md) | Embedded management HTTP/API and Svelte frontend. |
| [`:central:bootstrap`](central/bootstrap/README.md) | Runnable Central composition root and operator entrypoint. |
| [`:minecraft:shared`](minecraft/shared/README.md) | Common Minecraft lifecycle and loader bridge. |
| [`:minecraft:fabric`](minecraft/fabric/README.md) | Fabric entrypoints, hooks, and packaged mod. |
| [`:minecraft:neoforge`](minecraft/neoforge/README.md) | NeoForge entrypoints, hooks, and packaged mod. |
| [`:hytale:server`](hytale/server/README.md) | Hytale server plugin adapter. |

Fabric and NeoForge are alternative Minecraft integrations. Central's SQLite, Discord, and web-panel modules are assembled by `:central:bootstrap`; game adapters do not depend on Central.

## Documentation

- [Architecture and runtime diagrams](.docs/DIAGRAMS.md)
- [Central operations guide](.docs/modules/central/README.md)
- [Discord integration guide](.docs/modules/discord/README.md)
- [Web panel guide](.docs/modules/web-admin/README.md)
- [Synchronization behavior](.docs/SYNCHRONIZATION.md)
- [Protocol reference](.docs/PROTOCOL.md)
- [Minecraft mod API](.docs/API.md)
- [Vanilla-client compatibility checklist](.docs/modules/minecraft/COMPATIBILITY.md)
- [Game-server integration development](COMPAT-DEVELOPMENT-JAVA.md)
- [Standalone C++ and C# integrations](COMPAT-DEVELOPMENT.md)
- [Release changelog](CHANGELOG.md)
