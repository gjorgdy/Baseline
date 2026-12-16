# Baseline architecture diagrams

Only the Gradle module structure is shown as a C4 diagram. Sequence diagrams describe runtime communication and synchronization.

## Project growth

The chart counts lines in tracked `.java`, `.kt`, `.js`, `.html`, and `.css` files, including tests and blank lines. Each point is the latest commit with that author date; dates without commits are omitted. Documentation, build files, assets, and uncommitted changes are excluded.

```mermaid
xychart-beta
    title "Tracked source lines by date"
    x-axis ["Nov 29", "Nov 30", "Dec 1", "Dec 2", "Dec 3", "Dec 4", "Dec 5", "Dec 6", "Dec 7", "Dec 8", "Dec 9", "Dec 11", "Dec 12", "Dec 13", "Dec 14", "Dec 16"]
    y-axis "Lines" 0 --> 50000
    line [1003, 2911, 3409, 4345, 6137, 10895, 15042, 19650, 22646, 23774, 27962, 32171, 36583, 38217, 43725, 45318]
```

## Historical source lines by pre-reorganization module

This snapshot records the former module layout at the Dec 16 source-count checkpoint. It predates the `:common:*` and `:central:*` extraction and is not a count of the current Gradle modules.

```mermaid
xychart-beta
    title "Tracked source lines by former Gradle module (Dec 16)"
    x-axis ["core", "client", "minecraft:shared", "minecraft:fabric", "minecraft:neoforge", "central", "discord", "web-admin"]
    y-axis "Lines" 0 --> 15000
    bar [3037, 8474, 958, 3009, 3226, 13238, 5922, 7454]
```

## Current Gradle module structure

```mermaid
C4Component
    title Current Baseline Gradle modules

    Container_Boundary(common, "Common libraries") {
        Component(protocol, ":common:protocol", "Java library", "Protocol models, JSON codecs, and validation")
        Component(networking, ":common:networking", "Java library", "Relay transport, connection services, and caches")
        Component(client, ":common:client", "Java library", "Client presentation and media features")
        Component(gameServer, ":common:gameserver", "Java library", "Game-neutral server lifecycle and relay orchestration")
    }

    Container_Boundary(centralModules, "Central") {
        Component(application, ":central:application", "Java library", "Use cases, domain services, and ports")
        Component(sqlite, ":central:sqlite", "Java library", "SQLite schema and persistence adapters")
        Component(discord, ":central:discord", "Java library", "Optional Discord integration")
        Component(webpanel, ":central:webpanel", "Java library", "Management API and Svelte frontend")
        Component(bootstrap, ":central:bootstrap", "Java application", "Runnable composition root")
    }

    Container_Boundary(gameAdapters, "Game adapters") {
        Component(minecraftShared, ":minecraft:shared", "Java library", "Common Minecraft adapter")
        Component(fabric, ":minecraft:fabric", "Fabric mod", "Minecraft Fabric adapter")
        Component(neoforge, ":minecraft:neoforge", "NeoForge mod", "Minecraft NeoForge adapter")
        Component(hytaleServer, ":hytale:server", "Hytale plugin", "Hytale server adapter")
    }

    Rel(networking, protocol, "Depends on")
    Rel(client, networking, "Depends on")
    Rel(client, protocol, "Depends on")
    Rel(gameServer, networking, "Depends on")
    Rel(gameServer, protocol, "Depends on")
    Rel(application, protocol, "Depends on")
    Rel(sqlite, application, "Implements persistence port")
    Rel(discord, application, "Depends on")
    Rel(discord, protocol, "Depends on")
    Rel(webpanel, application, "Depends on")
    Rel(bootstrap, application, "Composes")
    Rel(bootstrap, sqlite, "Composes")
    Rel(bootstrap, discord, "Hosts")
    Rel(bootstrap, webpanel, "Hosts")
    Rel(bootstrap, networking, "Composes")
    Rel(bootstrap, protocol, "Composes")
    Rel(minecraftShared, gameServer, "Depends on")
    Rel(minecraftShared, client, "Depends on")
    Rel(fabric, minecraftShared, "Packages")
    Rel(fabric, protocol, "Packages")
    Rel(fabric, networking, "Packages")
    Rel(fabric, client, "Packages")
    Rel(fabric, gameServer, "Packages")
    Rel(neoforge, minecraftShared, "Packages")
    Rel(neoforge, protocol, "Packages")
    Rel(neoforge, networking, "Packages")
    Rel(neoforge, client, "Packages")
    Rel(neoforge, gameServer, "Packages")
    Rel(hytaleServer, gameServer, "Depends on")
```

Arrows point from consumers to their dependencies. Fabric and NeoForge are alternative loader adapters, not dependencies of Central. The runnable `:central:bootstrap` module hosts the application, SQLite, Discord, and web-panel modules.

## Communication: chat and event routing

```mermaid
sequenceDiagram
    actor Player as Player on server A
    participant ServerA as Minecraft or Hytale server A
    participant Central as Central relay
    participant ServerB as Minecraft or Hytale server B
    participant Discord

    Player->>ServerA: Send chat or trigger an event
    ServerA->>Central: MESSAGE or EVENT (WebSocket / JSON)
    Central->>ServerB: Deliver to matching channel audience
    Note over ServerA,ServerB: Network chat reaches connected servers; server-local chat stays on its server. A server ignores its own echoed message or event.
    opt Discord mapping is enabled
        Central->>Discord: Forward mapped chat or event
    end
    opt Discord message is submitted
        Discord->>Central: Submit chat
        Central->>ServerB: Route to matching channel audience
    end
    opt Image upload is delivered to Discord
        ServerA->>Central: Binary image-upload frame (WebSocket)
        Central->>Discord: Upload image to mapped channel
        Discord-->>Central: Accepted message with media proxy URL
        Central->>ServerB: Send notice containing proxy URL to that channel audience
        Note over Central,Discord: On upload failure or missing usable proxy URL, no notice is sent
    end
```

## Synchronization: initial state, user profiles, and whitelist

```mermaid
sequenceDiagram
    participant GameServer as Minecraft or Hytale server adapter
    participant Central as Central relay
    participant Database as Account database (SQLite)

    GameServer->>Central: HELLO with server name, platform, and token
    Central->>Database: Resolve token to registered server
    Database-->>Central: Registration data
    Central->>Central: Collect online players from connected server statuses
    Central-->>GameServer: WELCOME
    loop For each initial-state chunk
        Central-->>GameServer: SYNC (online players by platform)
    end
    loop For each online player
        GameServer->>Central: USER_SUBSCRIBE (platform + UUID)
        Central->>Database: Read nickname and role color
        Database-->>Central: Current user profile
        Central-->>GameServer: USER_UPDATE
    end
    GameServer->>Central: WHITELIST_REQUEST
    Central->>Database: Read server-scoped whitelist
    Database-->>Central: Whitelist entries
    loop For each whitelist chunk
        Central-->>GameServer: WHITELIST_SYNC chunk
    end

    opt Scoped role assignment, role mapping, or platform identity changes
        Database->>Central: Role or identity event
        Central->>Database: Re-read affected server whitelist and profiles
        Central-->>GameServer: WHITELIST_SYNC chunks
        opt A cached online player was removed
            GameServer->>GameServer: Remove player on platform thread
        end
    end

    loop For each login attempt
        GameServer->>Central: PLAYER_LOGIN_CHECK (platform + UUID + current username)
        Central->>Database: Read current nickname, colour, and scoped access
        Database-->>Central: Latest profile and access decision
        Central-->>GameServer: PLAYER_LOGIN_RESULT
    end

    opt Online player profile changes
        Database->>Central: Account or role change
        Central-->>GameServer: USER_UPDATE to matching platform subscribers
    end
    opt Player goes offline
        Central-->>GameServer: PLAYER_PRESENCE (offline)
        GameServer->>Central: USER_UNSUBSCRIBE (platform + UUID)
    end
```

Each adapter applies the `SYNC` snapshot only after receiving all chunks, then subscribes to online players in its own platform namespace and caches only their profile updates. Central removes those subscriptions and cached profiles when a player goes offline or a server disconnects. Profile changes use `USER_UPDATE` and are sent only to matching platform subscribers. Each integration replaces its active player-profile cache only after all whitelist chunks arrive. It consults its local cache only while the relay is disconnected; when connected, every join gets a fresh profile and access decision, and an unavailable enabled-whitelist check is denied.

## Synchronization: Discord accounts and roles

```mermaid
sequenceDiagram
    participant Discord
    participant Integration as Discord integration
    participant Central as Central account service
    participant Database as Account database (SQLite)
    actor Admin as Console or web admin

    loop At startup, when either side changes, and periodically
        opt Discord nickname or mapped role change
            Discord->>Integration: Provide nickname updates and mapped role definitions
            Integration->>Central: Import linked account changes
            Central->>Database: Persist updated account state
        end
        opt Central account or role change
            Admin->>Central: Submit changes through console or web admin
            Central->>Database: Persist changes through account service
        end
        Integration->>Central: Read linked account state for reconciliation
        Central-->>Integration: Current account and role state
        Integration->>Discord: Reconcile linked nicknames and roles
    end
```

## Implementation references

- [Protocol and sync semantics](PROTOCOL.md)
- [Project overview and module guides](../README.md)
- [Central relay](modules/central/README.md), [common networking/client guide](modules/client/README.md), and [protocol models](modules/core/README.md)
- [Discord integration](modules/discord/README.md), [web panel](modules/web-admin/README.md), [shared Minecraft adapter](modules/minecraft/shared/README.md), [Fabric adapter](modules/minecraft/fabric/README.md), [NeoForge adapter](modules/minecraft/neoforge/README.md), and [Hytale server plugin](../hytale/server/README.md)