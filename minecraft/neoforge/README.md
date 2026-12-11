# Minecraft NeoForge

This module adapts Baseline's shared client, protocol, and Minecraft runtime libraries to NeoForge, registering the Minecraft server/client hooks and mixins for chat, events, nicknames, whitelist checks, image sharing, and media previews. Its mod metadata targets NeoForge 1.21.1.

It packages `core`, `client`, `minecraft:shared`, and the client preview runtime dependencies into the mod artifact. Java 21 is the runtime target for Minecraft 1.21.1. Gradle builds from the repository root require JDK 25 or newer because root configuration resolves Fabric Loom, even when building only this module.

Build the mod from the repository root:

```powershell
.\gradlew.bat :minecraft:neoforge:build
```

See the primary [README](../../README.md) for development-server and installation instructions, and the [vanilla-client compatibility checklist](../COMPATIBILITY.md) for the join test.