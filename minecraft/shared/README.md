# Minecraft Shared

This platform-neutral Java module owns server lifecycle orchestration shared by the Fabric and NeoForge adapters. It deliberately avoids Minecraft API types because the loader modules target different Minecraft versions.

Build the module from the repository root:

```powershell
.\gradlew.bat :minecraft:shared:build
```

See the primary [README](../../README.md) for project and mod setup instructions.