# Common Game Server Runtime

Gradle module `:common:gameserver` owns game-neutral server lifecycle and relay orchestration, including status and presence publication, profile and whitelist checks, cached admission behavior, and the `ServerRuntimeHost` platform boundary. Minecraft and Hytale APIs remain in their adapter modules.

**Direct project dependencies:** `:common:networking` and `:common:protocol`.

Run its tests from the repository root with `.\gradlew.bat :common:gameserver:test`.

See the root [README](../../README.md) for the full module map and dependency graph.