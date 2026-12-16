# Minecraft NeoForge Adapter

Gradle module `:minecraft:neoforge` supplies the NeoForge entrypoints, game hooks, client payloads, and distributable mod packaging. It compiles the shared Minecraft sources against NeoForge's mappings and packages Baseline's common libraries into the mod artifact.

**Direct project dependencies:** `:common:protocol`, `:common:networking`, `:common:client`, `:common:gameserver`, and `:minecraft:shared`.

Build and test with `.\gradlew.bat :minecraft:neoforge:build`.

See the [NeoForge guide](../../.docs/modules/minecraft/neoforge/README.md), [vanilla-client compatibility checklist](../../.docs/modules/minecraft/COMPATIBILITY.md), and root [README](../../README.md).