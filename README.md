> **Notice:** This project is for a large part developed using AI, intended for use with my own Discord and game servers.
> Expect rough edges; review and test it before relying on it.

# Baseline

## What Is It?
Baseline itself is a central server made to connect a Discord server and game servers (currently only Minecraft) together.
It syncs nicknames, roles (with their colors), and chats between all servers.
With the intention of allowing players to chat across servers while keeping their identities consistent.

## Target Audience
Baseline is not intensively scalable as of now, it is best used for a single Discord server with a handful of game servers.
Targeting a small to medium-sized community, it should be able to handle a decent amount of players.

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

### Set Up your Network

1. **Start Central.** Copy `example.env` to `.env`, then run `docker compose up --build -d`. OIDC is optional; without it, the admin panel accepts loopback connections only (inside Compose it is not reachable through the published host port). Configure OIDC to use the published panel port, or set `WEB_ADMIN_ENABLED=false` to disable the panel. The relay is available at `ws://<central-host>:25579/baseline` by default. See [Central's Docker Compose guide](.docs/modules/central/README.md#docker-compose) and [OIDC setup](.docs/modules/central/README.md#pocket-id-oidc) for details.
2. **Install the mod.** Install the Fabric or NeoForge mod that matches your game server, then start the server once. This creates `config/baseline/config.json5`.
3. **Register the game server.** In the Central console, run `account server register <server-id> <display-name>` (for example, `account server register survival Survival`), or register it in the admin panel. Save the generated access token.
4. **Connect the mod.** In `config/baseline/config.json5`, set `central_server.url` to the relay URL reachable from the game server and `central_server.access_token` to the token you saved. Restart the game server.
5. **Optional Discord setup.** Configure `DISCORD_*` settings in `.env` or use the admin panel's Settings for fields not assigned there; environment-managed fields are disabled in the panel with an explanation. Invite the bot to your Discord server, then use `/baseline channel link` or `/server channel link` to map channels and `/baseline role link` to map roles.

### Set Up Whitelist Roles

1. In `config/baseline/config.json5`, leave `whitelist.enabled` set to `true` and `whitelist.role_id` set to `whitelist` (the defaults). When the game server connects, Central creates its whitelist role, such as `survival/whitelist`.
2. In Discord, run `/baseline role link` and map that Baseline role to the Discord role that should grant access.
3. Link each player's Discord and Minecraft accounts with `/baseline account link-username`, then give the linked Discord user the mapped role. Baseline syncs that role to the Minecraft whitelist.

## Module guides

- [Core](.docs/modules/core/README.md) — protocol types and shared chat utilities.
- [Client](.docs/modules/client/README.md) — relay connection, chat dispatch, and media previews.
- [Central](.docs/modules/central/README.md) — relay service, accounts, and console commands.
- [Discord](.docs/modules/discord/README.md) — optional Discord bot and integrations.
- [Web Admin](.docs/modules/web-admin/README.md) — central management panel, normally bound to loopback.
- [Minecraft Shared](.docs/modules/minecraft/shared/README.md) — shared Minecraft runtime.
- [Minecraft Fabric](.docs/modules/minecraft/fabric/README.md) — Fabric 26.3 mod.
- [Minecraft NeoForge](.docs/modules/minecraft/neoforge/README.md) — NeoForge 1.21.1 mod.
- [Vanilla-client compatibility](.docs/modules/minecraft/COMPATIBILITY.md) — version matrix and local join-check procedure.

See [DIAGRAMS.md](.docs/DIAGRAMS.md) for architecture diagrams and the project's historical source-size timeline.

See [SYNCHRONIZATION.md](.docs/SYNCHRONIZATION.md) for synchronized objects, event triggers, and reconciliation behavior.

## Protocol

See [PROTOCOL.md](.docs/PROTOCOL.md) for wire-message formats, directions, fields, and validation rules.

## Mod API

See [API.md](.docs/API.md) for the public Minecraft API, Maven Local coordinates, and integration examples.
