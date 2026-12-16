# Minecraft Fabric Adapter

Gradle module `:minecraft:fabric` supplies the Fabric entrypoints, game hooks, client payloads, and distributable mod packaging. It compiles the shared Minecraft sources against Fabric's mappings and packages Baseline's common libraries into the mod artifact.

**Direct project dependencies:** `:common:protocol`, `:common:networking`, `:common:client`, `:common:gameserver`, and `:minecraft:shared`.

Build and test with `.\gradlew.bat :minecraft:fabric:build`.

See the [Fabric guide](../../.docs/modules/minecraft/fabric/README.md), [vanilla-client compatibility checklist](../../.docs/modules/minecraft/COMPATIBILITY.md), and root [README](../../README.md).