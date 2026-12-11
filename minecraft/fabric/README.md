# Minecraft Fabric

This module adapts Baseline's shared client, protocol, and Minecraft runtime libraries to Fabric, registering the Minecraft server/client hooks and mixins for chat, events, nicknames, whitelist checks, image sharing, and media previews. Its mod metadata targets Fabric Loader and Minecraft 26.3.

It packages `core`, `client`, `minecraft:shared`, and the client preview runtime dependencies into the mod artifact. Java 25 or newer is required for the Fabric 26.3 development environment.

Build the mod from the repository root:

```powershell
.\gradlew.bat :minecraft:fabric:build
```

See the primary [README](../../README.md) for development-server and installation instructions, and the [vanilla-client compatibility checklist](../COMPATIBILITY.md) for the join test.