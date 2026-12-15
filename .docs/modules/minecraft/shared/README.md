# Minecraft Shared

This platform-neutral Java module owns server lifecycle orchestration shared by the Fabric and NeoForge adapters. It deliberately avoids Minecraft API types because the loader modules target different Minecraft versions.

The shared runtime forwards a client's mention-prefix query through the server's `RelayConnection` and routes a correlated result back through the loader host on the server thread. The central relay only receives authenticated server requests; game clients never connect to the central service directly. Loader-specific payload registration and client UI behavior live in the Fabric and NeoForge modules.

Build the module from the repository root:

```powershell
.\gradlew.bat :minecraft:shared:build
```

See the primary [README](../../../../README.md) for project and mod setup instructions.