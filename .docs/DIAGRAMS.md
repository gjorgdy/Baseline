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

## Current source lines by module

Counts at `HEAD` (Dec 16) use the same tracked-source scope as the growth chart, including tests and blank lines. Minecraft loader adapters are counted as separate Gradle modules.

```mermaid
xychart-beta
    title "Tracked source lines by Gradle module (Dec 16)"
    x-axis ["core", "client", "minecraft:shared", "minecraft:fabric", "minecraft:neoforge", "central", "discord", "web-admin"]
    y-axis "Lines" 0 --> 15000
    bar [3037, 8474, 958, 3009, 3226, 13238, 5922, 7454]
```

## Gradle module structure

```mermaid
C4Component
    title Logical component view of Baseline Gradle modules

    Container_Boundary(modules, "Baseline Gradle modules (logical source view)") {
        Component(core, "core", "Java library", "Shared protocol models, validation, and JSON encoding/decoding")
        Component(client, "client", "Java library", "Relay connection, chat/event policies, nickname and whitelist support, and media features")
        Component(serverRuntime, "server-runtime", "Java library", "Game-neutral server lifecycle, relay, profile, and whitelist handling")
        Component(minecraftShared, "minecraft:shared", "Java library", "Minecraft loader compatibility host for the shared server runtime")
        Component(fabric, "minecraft:fabric", "Fabric mod", "Minecraft 26.3 loader adapter")
        Component(neoforge, "minecraft:neoforge", "NeoForge mod", "Minecraft 1.21.1 loader adapter")
        Component(hytaleServer, "hytale:server", "Hytale plugin", "Server-side Hytale 0.8.2 adapter")
        Component(central, "central", "Java application", "Runnable relay, account persistence, console, and composition root")
        Component(discord, "discord", "Java library", "Optional JDA chat, account, role, nickname, and status integration")
        Component(webAdmin, "web-admin", "Java library", "Embedded loopback web dashboard and admin service contract")
    }

    Rel(client, core, "Depends on")
    Rel(serverRuntime, client, "Depends on")
    Rel(serverRuntime, core, "Depends on")
    Rel(minecraftShared, serverRuntime, "Depends on")
    Rel(fabric, core, "Packages")
    Rel(fabric, client, "Packages")
    Rel(fabric, minecraftShared, "Packages")
    Rel(neoforge, core, "Packages")
    Rel(neoforge, client, "Packages")
    Rel(neoforge, minecraftShared, "Packages")
    Rel(hytaleServer, serverRuntime, "Packages")
    Rel(central, core, "Composes")
    Rel(central, client, "Composes")
    Rel(central, discord, "Hosts when enabled")
    Rel(central, webAdmin, "Hosts and supplies an admin-service adapter for")
    Rel(discord, core, "Depends on")
```

Fabric and NeoForge are alternative loader adapters, not dependencies of the central application. The two mods package the shared libraries into their mod artifacts; `discord` and `web-admin` run as embedded modules inside the central process.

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
- [Central relay](modules/central/README.md), [client library](modules/client/README.md), and [core protocol](modules/core/README.md)
- [Discord integration](modules/discord/README.md), [web admin](modules/web-admin/README.md), [server runtime](../server-runtime/README.md), [shared Minecraft runtime](modules/minecraft/shared/README.md), [Fabric adapter](modules/minecraft/fabric/README.md), [NeoForge adapter](modules/minecraft/neoforge/README.md), and [Hytale server plugin](../hytale/server/README.md)