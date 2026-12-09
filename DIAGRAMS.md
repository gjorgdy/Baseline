# Baseline architecture diagrams

These Mermaid diagrams use the C4 model to describe Baseline's system context, runtime containers, Gradle module dependencies, and the main communication and synchronization flows. The module view is a logical source-code view: Gradle library modules are not separate runtime processes.

## System context

```mermaid
C4Context
    title Baseline system context

    Person(player, "Minecraft player", "Uses shared chat and server events in-game")
    Person(operator, "Network operator", "Registers servers and manages accounts, roles, and channels")
    System(baseline, "Baseline", "Self-hosted relay and Minecraft integrations for a server network")
    System_Ext(minecraft, "Minecraft Java server", "Hosts the Fabric or NeoForge Baseline mod")
    System_Ext(discord, "Discord", "Optional community chat, account, role, and status integration")
    System_Ext(mojang, "Mojang services", "Resolves Minecraft usernames when requested")

    Rel(player, minecraft, "Plays on")
    Rel(minecraft, baseline, "The installed mod relays chat, events, and status")
    Rel(operator, baseline, "Operates through the central console or local admin panel")
    Rel(baseline, discord, "Optionally relays mapped chat/events and synchronizes linked account data", "JDA / webhooks")
    Rel(baseline, mojang, "Looks up Minecraft usernames", "HTTPS")
```

## Runtime containers

```mermaid
C4Container
    title Baseline runtime containers

    Person(player, "Minecraft player", "Uses the Minecraft server and optional client-side previews")
    Person(operator, "Network operator", "Runs and administers the relay")
    System_Ext(discord, "Discord", "Optional external chat and community platform")

    System_Boundary(baseline, "Baseline") {
        Container(mcServer, "Minecraft server with Baseline mod", "Fabric 26.3 or NeoForge 1.21.1", "Connects to central; handles in-game chat, events, whitelist checks, and server status")
        Container(mcClient, "Optional Minecraft client mod", "Fabric or NeoForge mod", "Adds client-side media previews and sends image-upload chunks through the server")
        Container(central, "Central relay", "Java application", "WebSocket relay, account services, operator console, and embedded optional integrations")
        Container(adminBrowser, "Admin workspace", "Browser HTML/CSS/JavaScript", "Dashboard served by the central application")
        ContainerDb(accounts, "Account database", "SQLite", "Accounts, identity links, roles, server registrations, and integration mappings")
    }

    Rel(player, mcServer, "Chats and plays")
    Rel(player, mcClient, "Uses optional previews and image sharing")
    Rel(mcClient, mcServer, "Sends image chunks", "Minecraft custom payload")
    Rel(mcServer, central, "Registers and exchanges chat, events, status, and sync requests", "WebSocket; UTF-8 JSON and binary image uploads")
    Rel(central, mcServer, "Returns routed messages, registration data, and sync snapshots", "WebSocket; JSON")
    Rel(operator, central, "Uses the local console")
    Rel(operator, adminBrowser, "Uses the dashboard")
    Rel(adminBrowser, central, "Loads pages, reads overview, submits actions, receives overview updates", "Loopback HTTP; JSON and SSE")
    Rel(central, accounts, "Reads and writes account and server data", "SQLite")
    Rel(central, discord, "Optionally relays chat/events and performs account/role integration", "JDA and webhooks")
```

The admin panel binds to loopback by default and has no separate login. Keep it local or access it through a trusted SSH tunnel; do not expose its port publicly.

## Gradle module structure

```mermaid
C4Component
    title Logical component view of Baseline Gradle modules

    Container_Boundary(modules, "Baseline Gradle modules (logical source view)") {
        Component(core, "core", "Java library", "Shared protocol models, validation, and JSON encoding/decoding")
        Component(client, "client", "Java library", "Relay connection, chat/event policies, nickname and whitelist support, and media features")
        Component(minecraftShared, "minecraft:shared", "Java library", "Loader-independent Minecraft server lifecycle orchestration")
        Component(fabric, "minecraft:fabric", "Fabric mod", "Minecraft 26.3 loader adapter")
        Component(neoforge, "minecraft:neoforge", "NeoForge mod", "Minecraft 1.21.1 loader adapter")
        Component(central, "central", "Java application", "Runnable relay, account persistence, console, and composition root")
        Component(discord, "discord", "Java library", "Optional JDA chat, account, role, nickname, and status integration")
        Component(webAdmin, "web-admin", "Java library", "Embedded loopback web dashboard and admin service contract")
    }

    Rel(client, core, "Depends on")
    Rel(minecraftShared, client, "Depends on")
    Rel(fabric, core, "Packages")
    Rel(fabric, client, "Packages")
    Rel(fabric, minecraftShared, "Packages")
    Rel(neoforge, core, "Packages")
    Rel(neoforge, client, "Packages")
    Rel(neoforge, minecraftShared, "Packages")
    Rel(central, core, "Composes")
    Rel(central, client, "Composes")
    Rel(central, discord, "Hosts when enabled")
    Rel(central, webAdmin, "Hosts and supplies an admin-service adapter for")
    Rel(discord, core, "Depends on")
```

Fabric and NeoForge are alternative loader adapters, not dependencies of the central application. The two mods package the shared libraries into their mod artifacts; `discord` and `web-admin` run as embedded modules inside the central process.

## Communication: chat and event routing

```mermaid
C4Dynamic
    title Network chat and event routing

    Container(serverA, "Minecraft server A mod", "Fabric or NeoForge", "Publishes local or network-scope messages")
    Container(central, "Central relay", "Java application", "Authenticates sources and routes by channel audience")
    Container(serverB, "Minecraft server B mod", "Fabric or NeoForge", "Receives messages for its channel audience")
    System_Ext(discord, "Discord", "Optional linked channels")

    RelIndex(1, serverA, central, "Sends MESSAGE or EVENT", "WebSocket / JSON")
    RelIndex(2, central, serverB, "Validates and routes CHAT or EVENT to matching audience", "WebSocket / JSON")
    RelIndex(3, central, discord, "Forwards mapped chat/events when integration is enabled", "JDA / webhook")
    RelIndex(4, discord, central, "Submits Discord chat for relay", "JDA")
```

Network-scope chat is delivered to connected servers; a server-local channel is delivered only to that server. A Minecraft server ignores its own echoed chat/events, preserving its local announcements. Image uploads use a separate binary WebSocket frame from the Minecraft server to central; on successful Discord delivery, central sends an image-share chat notice to that channel's audience.

## Synchronization: Minecraft registration, nicknames, and whitelist

```mermaid
C4Dynamic
    title Minecraft registration and snapshot synchronization

    Container(mcServer, "Minecraft server mod", "Fabric or NeoForge", "Owns the relay connection and local whitelist cache")
    Container(central, "Central relay", "Java application", "Authenticates servers and reads account state")
    ContainerDb(accounts, "Account database", "SQLite", "Stores registered server credentials and account/role data")

    RelIndex(1, mcServer, central, "Sends HELLO with server ID and token", "WebSocket / JSON")
    RelIndex(2, central, accounts, "Validates the registered server and reads account data", "SQLite")
    RelIndex(3, central, mcServer, "Sends WELCOME, initial NICK_SYNC, and initial WHITELIST_SYNC", "WebSocket / JSON")
    RelIndex(4, mcServer, central, "Requests WHITELIST_SYNC every 30 seconds; sends NICK_REQUEST for individual lookups", "WebSocket / JSON")
    RelIndex(5, central, accounts, "Reads the server-scoped allowlist or requested nickname/role color", "SQLite")
    RelIndex(6, central, mcServer, "Sends chunked WHITELIST_SYNC or a NICK response", "WebSocket / JSON")
```

The central server sends a full nickname/role-color snapshot at registration; individual `NICK_REQUEST`/`NICK` frames serve later lookups. Whitelist snapshots are chunked, and the mod replaces its active allowlist only after all chunks arrive. It persists the last complete snapshot with an HMAC bound to the server ID and token, accepts that cache for at most one hour, and denies new joins if whitelist enforcement is enabled but no valid fresh snapshot is available.

The Discord integration also synchronizes linked account nicknames and roles: it imports Discord nickname changes and mapped role definitions into central account state, then reconciles linked account state back to Discord after startup, on account changes, and periodically. Admin actions from the console or web panel update the same central account service and SQLite store.

## Implementation references

- [Protocol and sync semantics](PROTOCOL.md)
- [Project overview and module guides](README.md)
- [Central relay](central/README.md), [client library](client/README.md), and [core protocol](core/README.md)
- [Discord integration](discord/README.md), [web admin](web-admin/README.md), and [Minecraft adapters](minecraft/shared/README.md)