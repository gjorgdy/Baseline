# Baseline architecture diagrams

Module dependencies and historical measurements are tables for readability. Runtime communication and synchronization are shown with sequence diagrams.

## Project growth

The table counts lines in tracked `.java`, `.kt`, `.js`, `.html`, and `.css` files, including tests and blank lines. Each point is the latest commit with that author date; dates without commits are omitted. Documentation, build files, assets, and uncommitted changes are excluded.

| Author date | Tracked source lines |
| --- | ---: |
| Nov 29 | 1,003 |
| Nov 30 | 2,911 |
| Dec 1 | 3,409 |
| Dec 2 | 4,345 |
| Dec 3 | 6,137 |
| Dec 4 | 10,895 |
| Dec 5 | 15,042 |
| Dec 6 | 19,650 |
| Dec 7 | 22,646 |
| Dec 8 | 23,774 |
| Dec 9 | 27,962 |
| Dec 11 | 32,171 |
| Dec 12 | 36,583 |
| Dec 13 | 38,217 |
| Dec 14 | 43,725 |
| Dec 16 | 45,318 |

## Historical source lines by pre-reorganization module

This snapshot records the former module layout at the Dec 16 source-count checkpoint. It predates the `:common:*` and `:central:*` extraction and is not a count of the current Gradle modules.

| Former Gradle module | Tracked source lines |
| --- | ---: |
| `core` | 3,037 |
| `client` | 8,474 |
| `minecraft:shared` | 958 |
| `minecraft:fabric` | 3,009 |
| `minecraft:neoforge` | 3,226 |
| `central` | 13,238 |
| `discord` | 5,922 |
| `web-admin` | 7,454 |

## Current Gradle module structure

The diagram shows all direct Gradle project dependency relations, including test-only and non-transitive declarations. Arrows point from a module to the modules it depends on. Solid arrows are compile/runtime relations; the dashed arrow is test-only. External libraries and game APIs are omitted; packaging declarations reuse the project relations shown here. The grouping projects `:common`, `:central`, `:minecraft`, and `:hytale` do not contain module implementations.

```mermaid
flowchart LR
    subgraph Central["Central server"]
        direction TB
        Bootstrap[":central:bootstrap"]
        Application[":central:application"]
        Sqlite[":central:sqlite"]
        Discord[":central:discord"]
        WebPanel[":central:webpanel"]
    end

    subgraph Shared["Shared modules"]
        direction TB
        Protocol[":common:protocol"]
        Networking[":common:networking"]
        Client[":common:client"]
        GameServer[":common:gameserver"]
    end

    subgraph Clients["Game clients"]
        direction TB
        MinecraftShared[":minecraft:shared"]
        Fabric[":minecraft:fabric"]
        NeoForge[":minecraft:neoforge"]
        Hytale[":hytale:server"]
    end

    Client --> Networking
    Client --> Protocol
    Networking --> Protocol
    GameServer --> Networking
    GameServer --> Protocol

    Application --> Protocol
    Sqlite --> Application
    Discord --> Application
    Discord --> Protocol
    WebPanel --> Application
    Bootstrap --> Application
    Bootstrap --> Sqlite
    Bootstrap --> Discord
    Bootstrap --> WebPanel
    Bootstrap --> GameServer
    Bootstrap --> Networking
    Bootstrap --> Protocol
    Bootstrap -.-> Client

    MinecraftShared --> GameServer
    MinecraftShared --> Client
    Fabric --> MinecraftShared
    Fabric --> Protocol
    Fabric --> Networking
    Fabric --> Client
    Fabric --> GameServer
    NeoForge --> MinecraftShared
    NeoForge --> Protocol
    NeoForge --> Networking
    NeoForge --> Client
    NeoForge --> GameServer
    Hytale --> GameServer
    Hytale --> Client
```

Central server and game clients are separate groups; shared modules are used by both. Hytale's `:common:client` relation is non-transitive. Fabric and NeoForge are alternative loader adapters, not dependencies of Central. The runnable `:central:bootstrap` module hosts the application, SQLite, Discord, and web-panel modules.

## Communication: chat and event routing

### Game-server chat and events

```mermaid
sequenceDiagram
    participant Player as Player
    participant ServerA as Server A
    participant Central as Central relay
    participant ServerB as Server B
    participant Discord

    Player->>ServerA: Send chat or event
    ServerA->>Central: MESSAGE or EVENT
    Central->>ServerB: Deliver to channel audience
    opt Discord mapping is enabled
        Central->>Discord: Forward mapped content
    end
    opt Discord message is submitted
        Discord->>Central: Submit chat
        Central->>ServerB: Route to channel audience
    end
```

Network chat reaches connected servers; server-local chat stays on its server. A server ignores its own echoed messages and events.

### Image upload notices

```mermaid
sequenceDiagram
    participant ServerA as Minecraft server
    participant Central as Central relay
    participant Discord
    participant ServerB as Game server

    ServerA->>Central: Binary image upload
    Central->>Discord: Upload to mapped channel
    Discord-->>Central: Accepted upload and proxy URL
    Central->>ServerB: Image-share notice with proxy URL
```

If the upload fails or Discord returns no usable proxy URL, no notice is sent.

## Synchronization: initial state, profiles, and whitelist

### Connection and initial snapshots

```mermaid
sequenceDiagram
    participant Server as Game server
    participant Central as Central relay
    participant Database as SQLite

    Server->>Central: HELLO with name, platform, and token
    Central->>Database: Resolve token to registered server
    Database-->>Central: Registration data
    Central->>Central: Collect online player statuses
    Central-->>Server: WELCOME
    Central-->>Server: SYNC chunks with online players
    Server->>Central: WHITELIST_REQUEST
    Central->>Database: Read scoped whitelist
    Database-->>Central: Whitelist entries
    Central-->>Server: WHITELIST_SYNC chunks
```

### Profiles and login

```mermaid
sequenceDiagram
    participant Server as Game server
    participant Central as Central relay
    participant Database as SQLite

    Server->>Central: USER_SUBSCRIBE with platform and UUID
    Central->>Database: Read user profile
    Database-->>Central: Nickname and role color
    Central-->>Server: USER_UPDATE
    Server->>Central: PLAYER_LOGIN_CHECK with platform and UUID
    Central->>Database: Read profile and access decision
    Database-->>Central: Current profile and decision
    Central-->>Server: PLAYER_LOGIN_RESULT
```

- Adapters apply `SYNC` and whitelist snapshots only after receiving all chunks.
- Adapters subscribe to online players by platform and UUID. Central removes subscriptions and cached profiles when a player goes offline or a server disconnects.
- Account and role changes send `USER_UPDATE` only to matching platform subscribers. Offline players also trigger `PLAYER_PRESENCE` and `USER_UNSUBSCRIBE`.
- Role, role-mapping, or platform identity changes cause Central to re-read affected whitelists and profiles and send replacement snapshots. Adapters apply revoked-player removals on the platform thread.
- Adapters use their local whitelist cache only while the relay is disconnected. While connected, every login gets a fresh profile and access decision; an unavailable enabled-whitelist check is denied.

## Synchronization: Discord accounts and roles

```mermaid
sequenceDiagram
    actor Admin as Console or web admin
    participant Central as Central account service
    participant Database as SQLite
    participant Integration as Discord integration
    participant Discord

    alt Central account or role change
        Admin->>Central: Submit changes
        Central->>Database: Persist changes
    else Discord nickname or mapped role change
        Discord->>Integration: Provide updates
        Integration->>Central: Import changes
        Central->>Database: Persist changes
    end
    Integration->>Central: Read linked account state
    Central-->>Integration: Current account and role state
    Integration->>Discord: Reconcile nicknames and roles
```

Reconciliation runs at startup, after either side changes, and every five minutes.

## Implementation references

- [Protocol and sync semantics](PROTOCOL.md)
- [Project overview and module guides](../README.md)
- [Central relay](modules/central/README.md)
- [Common client guide](modules/client/README.md) and [protocol models](modules/core/README.md)
- [Discord integration](modules/discord/README.md) and [web panel](modules/web-admin/README.md)
- [Shared Minecraft adapter](modules/minecraft/shared/README.md), [Fabric adapter](modules/minecraft/fabric/README.md), and [NeoForge adapter](modules/minecraft/neoforge/README.md)
- [Hytale server plugin](../hytale/server/README.md)
