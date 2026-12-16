# Minecraft Shared Adapter

Gradle module `:minecraft:shared` contains loader-neutral Minecraft integration code that bridges Minecraft callbacks and player operations to the shared game-server runtime and client features. Loader-specific events and packaging remain in the Fabric and NeoForge modules.

**Direct project dependencies:** `:common:gameserver` and `:common:client`.

Run its tests from the repository root with `.\gradlew.bat :minecraft:shared:test`.

See the [Minecraft shared guide](../../.docs/modules/minecraft/shared/README.md) and root [README](../../README.md).