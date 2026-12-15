# Minecraft Fabric

This module adapts Baseline's shared client, protocol, and Minecraft runtime libraries to Fabric, registering the Minecraft server/client hooks and mixins for chat, events, nicknames, whitelist checks, image sharing, media previews, and mention completion. Its mod metadata targets Fabric Loader and Minecraft 26.3.

It packages `core`, `client`, `minecraft:shared`, and the client preview runtime dependencies into the mod artifact. Java 25 or newer is required for the Fabric 26.3 development environment.

Build the mod from the repository root:

```powershell
.\gradlew.bat :minecraft:fabric:build
```

Mention suggestions use Fabric play payloads from the client to its game server and back; the server proxies bounded prefix queries through its authenticated central relay connection. Minecraft's native command-suggestion UI displays matching offline and online Discord-linked accounts. Both the client and a compatible Fabric server must have Baseline installed; unsupported servers keep ordinary chat behavior without autocomplete.

See the primary [README](../../../../README.md) for development-server and installation instructions, and the [vanilla-client compatibility checklist](../COMPATIBILITY.md) for the join test.