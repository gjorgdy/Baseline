# Minecraft NeoForge

This module adapts Baseline's shared client and protocol libraries to NeoForge, registering the Minecraft server/client hooks and mixins for chat, events, nicknames, whitelist checks, image sharing, and media previews. Its mod metadata targets NeoForge 1.21.1.

It packages `core`, `client`, and the client preview runtime dependencies into the mod artifact. Java 21 is required for Minecraft 1.21.1.

Build the mod from the repository root:

```powershell
.\gradlew.bat :minecraft:neoforge:build
```

See the primary [README](../../README.md) for development-server and installation instructions.