# Baseline

> **Notice:** This project is largely developed with AI and intended for the author's own Discord and game servers. Expect rough edges; review and test it before relying on it.

Baseline connects a Discord server with Minecraft and Hytale game servers. It synchronizes nicknames, roles (including colors), and chat so players can keep consistent identities across servers.

Designed for a single Discord server and a handful of game servers, Baseline targets small to medium-sized communities. It is not intended for large-scale deployments.

## Quick Start

The easiest way to get started is by starting the server using Docker Compose. Copy the ``example.env`` file to the same folder, rename it to ``.env`` and edit it as needed.

### Docker Compose

```yaml
services:
  baseline:
    image: ghcr.io/gjorgdy/baseline:latest
    container_name: baseline
    env_file:
      - .env
    volumes:
      - baseline-data:/data
    ports:
      - "80:80" # web panel port (for managing the central server)
      - "25579:25579" # websocket port (which the game servers connect to)
    command:
      - --host
      - 0.0.0.0
      - --admin-host
      - 0.0.0.0
      - --database
      - /data/baseline.sqlite
    restart: unless-stopped
    stdin_open: true
    tty: true

volumes:
   baseline-data:
```

### Game Servers

After having set up the central server, you can start setting up and connecting the game servers.

1. Download the mod file for your game version and mod-loader.
2. Install the mod file in your game server.
3. Start the game server once to let it generate a config file.
4. Register the server on the web panel or using the following command in the console; ``account server register <server-id> <display-name>``
5. Edit the config file to set the `websocket_url` to point to your websocket address and port and the `access_token` to the token received through the web panel or from the command.
6. Restart the game server and let it connect.

### Set up Whitelist Roles

1. In the integration's `config.json5`, leave `whitelist.enabled` set to `true` and `whitelist.role_id` set to `whitelist` (the defaults). When the game server connects, Central creates its whitelist role, such as `survival/whitelist`.
2. In Discord, run `/baseline role link` to map that Baseline role to the Discord role that should grant access.
3. Link each player's accounts with `/baseline account link-username` for Minecraft or `/baseline account link-hytale` with the Hytale player's UUID. Give the linked Discord user the mapped role; Baseline syncs it to the matching game's whitelist.

## Modules

To make development easier, Baseline is split into 13 separate modules. Each module has its own README with more details.

| Module | Responsibility |
| --- | --- |
| [`:common:protocol`](common/protocol/README.md) | Platform-neutral protocol models, codecs, and validation. |
| [`:common:networking`](common/networking/README.md) | Relay connection, configuration, profile/whitelist caches, and transport services. |
| [`:common:client`](common/client/README.md) | Client chat presentation, emoji/mention completion, image/link previews, and clipboard image preparation. |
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
