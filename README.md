> **Notice:** This project is for a large part developed using AI, intended for use with my own Discord and game servers.
> Expect rough edges; review and test it before relying on it.

# Baseline

## What Is It?
Baseline itself is a central server made to connect a Discord server and game servers (Minecraft and Hytale) together.
It syncs nicknames, roles (with their colors), and chats between all servers.
With the intention of allowing players to chat across servers while keeping their identities consistent.

## Target Audience
Baseline is not intensively scalable as of now, it is best used for a single Discord server with a handful of game servers.
Targeting a small to medium-sized community, it should be able to handle a decent amount of players.

## Quick start

### Requirements

- JDK 25 or newer to run Gradle from the repository root; the Fabric Loom plugin requires JVM 25 even for a module-specific build. Shared and server modules target Java 21, while the Fabric adapter targets Java 25.
- Runtime requirements depend on the target: Fabric 26.3 and Hytale 0.8.3 use Java 25, while the central service, common libraries, shared runtime, and NeoForge 1.21.1 target Java 21.
- Review and accept Minecraft's EULA before running a development server.

### Build

From the repository root, build the project:

```powershell
.\gradlew.bat build
```

### Set Up your Network

1. **Start Central.** Copy `example.env` to `.env`, then run `docker compose up --build -d`. OIDC is optional; without it, the admin panel accepts loopback connections only (inside Compose it is not reachable through the published host port). Configure OIDC to use the published panel port, or set `WEB_ADMIN_ENABLED=false` to disable the panel. The relay is available at `ws://<central-host>:25579/baseline` by default. See [Central's Docker Compose guide](.docs/modules/central/README.md#docker-compose) and [OIDC setup](.docs/modules/central/README.md#pocket-id-oidc) for details.
2. **Install the integration.** For Minecraft, install the matching Fabric or NeoForge mod; for Hytale, place `baseline-hytale-server-0.1.0.jar` in the Hytale server's mods directory. Start the server once to create its configuration.
3. **Register the game server.** In the Central console, run `account server register <server-id> <display-name>` (for example, `account server register survival Survival`), or register it in the admin panel. Save the generated access token.
4. **Connect the integration.** Set `central_server.url` to the relay URL reachable from the game server and `central_server.access_token` to the token you saved in the integration's `config.json5`, then restart the game server. Hytale creates this file in the plugin data directory.
5. **Optional Discord setup.** Configure `DISCORD_*` settings in `.env` or use the admin panel's Settings for fields not assigned there; environment-managed fields are disabled in the panel with an explanation. Invite the bot to your Discord server, then use `/baseline channel link` or `/server channel link` to map channels and `/baseline role link` to map roles.

### Set Up Whitelist Roles

1. In the integration's `config.json5` (Minecraft: `config/baseline/config.json5`; Hytale: the plugin data directory), leave `whitelist.enabled` set to `true` and `whitelist.role_id` set to `whitelist` (the defaults). When the game server connects, Central creates its whitelist role, such as `survival/whitelist`.
2. In Discord, run `/baseline role link` and map that Baseline role to the Discord role that should grant access.
3. Link each player's Discord and Minecraft accounts with `/baseline account link-username`; use `/baseline account link-hytale` with the Hytale player's UUID for Hytale. Give the linked Discord user the mapped role. Baseline syncs that role to the matching game's whitelist.

## Hytale development

Build the Hytale plugin with `.\gradlew.bat :hytale:server:build`. For local development, create `hytale/run/.env` with `HYTALE_SERVER_JAR` and `HYTALE_ASSETS_ZIP` pointing to your installed Hytale server and assets bundle, then run `.\gradlew.bat :hytale:server:runHytaleServer`. Gradle properties (`-PhytaleServerJar=... -PhytaleAssetsZip=...`) or process environment variables override `.env` values. See the [Hytale server guide](hytale/server/README.md) for plugin setup and development details.

For a Java/Gradle adapter using the shared runtime, see [DEVELOPMENT.md](DEVELOPMENT.md). For a standalone integration in C++ or C#, see [DEVELOPMENT-CPP-CSHARP.md](DEVELOPMENT-CPP-CSHARP.md).

## Gradle modules

The table lists the 13 implementation modules declared in `settings.gradle`. Gradle also creates the grouping projects `:common`, `:central`, `:minecraft`, and `:hytale` for these nested paths; those parents do not contain module implementations. Dependencies are direct project dependencies; external libraries and game APIs are omitted.

| Module | Responsibility | Direct project dependencies |
| --- | --- | --- |
| [`:common:protocol`](common/protocol/README.md) | Platform-neutral protocol models, codecs, and validation. | None |
| [`:common:networking`](common/networking/README.md) | Relay connection, configuration, profile/whitelist caches, and transport services. | `:common:protocol` |
| [`:common:client`](common/client/README.md) | Client chat presentation, mentions, image/link previews, and clipboard image preparation. | `:common:networking`, `:common:protocol` |
| [`:common:gameserver`](common/gameserver/README.md) | Game-neutral server lifecycle, relay orchestration, profile, and whitelist handling. | `:common:networking`, `:common:protocol` |
| [`:central:application`](central/application/README.md) | Central use cases, domain services, and application-owned ports. | `:common:protocol` |
| [`:central:sqlite`](central/sqlite/README.md) | SQLite schema and persistence adapters. | `:central:application` |
| [`:central:discord`](central/discord/README.md) | Optional Discord chat, account, role, and webhook adapter. | `:central:application`, `:common:protocol` |
| [`:central:webpanel`](central/webpanel/README.md) | Embedded management HTTP/API and Svelte frontend. | `:central:application` |
| [`:central:bootstrap`](central/bootstrap/README.md) | Runnable Central composition root and operator entrypoint. | `:central:application`, `:central:sqlite`, `:central:discord`, `:central:webpanel`, `:common:gameserver`, `:common:networking`, `:common:protocol` |
| [`:minecraft:shared`](minecraft/shared/README.md) | Common Minecraft lifecycle and loader bridge. | `:common:gameserver`, `:common:client` |
| [`:minecraft:fabric`](minecraft/fabric/README.md) | Fabric entrypoints, hooks, and packaged mod. | `:common:protocol`, `:common:networking`, `:common:client`, `:common:gameserver`, `:minecraft:shared` |
| [`:minecraft:neoforge`](minecraft/neoforge/README.md) | NeoForge entrypoints, hooks, and packaged mod. | `:common:protocol`, `:common:networking`, `:common:client`, `:common:gameserver`, `:minecraft:shared` |
| [`:hytale:server`](hytale/server/README.md) | Hytale server plugin adapter. | `:common:gameserver` |

Arrows point from a consumer to the project modules it directly depends on:

```mermaid
graph LR
  Client[common:client] --> Networking[common:networking]
  Networking --> Protocol[common:protocol]
  Client --> Protocol
  GameServer[common:gameserver] --> Networking
  GameServer --> Protocol
  CentralApplication[central:application] --> Protocol
  Sqlite[central:sqlite] --> CentralApplication
  Discord[central:discord] --> CentralApplication
  Discord --> Protocol
  WebPanel[central:webpanel] --> CentralApplication
  Bootstrap[central:bootstrap] --> CentralApplication
  Bootstrap --> Sqlite
  Bootstrap --> Discord
  Bootstrap --> WebPanel
  Bootstrap --> GameServer
  Bootstrap --> Networking
  Bootstrap --> Protocol
  MinecraftShared[minecraft:shared] --> GameServer
  MinecraftShared --> Client
  Fabric[minecraft:fabric] --> MinecraftShared
  NeoForge[minecraft:neoforge] --> MinecraftShared
  Fabric --> Client
  Fabric --> GameServer
  Fabric --> Networking
  Fabric --> Protocol
  NeoForge --> Client
  NeoForge --> GameServer
  NeoForge --> Networking
  NeoForge --> Protocol
  Hytale[hytale:server] --> GameServer
```

The Fabric and NeoForge adapters are alternative game integrations. Central's SQLite, Discord, and web-panel modules are assembled by `:central:bootstrap`; the game adapters do not depend on Central.

See [DIAGRAMS.md](.docs/DIAGRAMS.md) for runtime sequence diagrams, [Central's operations guide](.docs/modules/central/README.md), the [Discord integration guide](.docs/modules/discord/README.md), the [web panel guide](.docs/modules/web-admin/README.md), and the [vanilla-client compatibility checklist](.docs/modules/minecraft/COMPATIBILITY.md).

See [DIAGRAMS.md](.docs/DIAGRAMS.md) for architecture diagrams and the project's historical source-size timeline.

See [SYNCHRONIZATION.md](.docs/SYNCHRONIZATION.md) for synchronized objects, event triggers, and reconciliation behavior.

## Protocol

See [PROTOCOL.md](.docs/PROTOCOL.md) for wire-message formats, directions, fields, and validation rules.

## Mod API

See [API.md](.docs/API.md) for the public Minecraft API, Maven Local coordinates, and integration examples.
