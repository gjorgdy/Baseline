# Common Game Server Runtime

Gradle module `:common:gameserver` owns game-neutral server lifecycle and relay orchestration, including status and presence publication, profile and whitelist checks, cached admission behavior, and the `ServerRuntimeHost` platform boundary. Its `GameServerConfig` extends `ClientConfig` with `this_server`, `whitelist`, `events`, and `language` categories. Platforms register their event defaults and language messages through `GameServerConfigDefaults`; they can also register additional object-valued categories. Unregistered `events` and `language` categories are empty by default. Minecraft and Hytale APIs remain in their adapter modules.

**Direct project dependencies:** `:common:networking` and `:common:protocol`.

Run its tests from the repository root with `.\gradlew.bat :common:gameserver:test`.

See the root [README](../../README.md) for the full module map and dependency graph.