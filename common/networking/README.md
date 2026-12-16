# Common Networking

Gradle module `:common:networking` contains the reusable relay connection and WebSocket lifecycle, server/client configuration, profile and whitelist caches, and transport-level chat/event/image services. It is independent of Minecraft and Hytale APIs; the game-neutral server orchestration is in `:common:gameserver`.

**Direct project dependencies:** `:common:protocol`.

Run its tests from the repository root with `.\gradlew.bat :common:networking:test`.

See the root [README](../../README.md) for the full module map and dependency graph.