# Common Networking

Gradle module `:common:networking` contains the reusable relay connection and WebSocket lifecycle, profile and whitelist caches, and transport-level chat/event/image services. Its `ClientConfig` stores `platform` and `central_server` as object-valued categories; `:common:gameserver` extends that base for game-server settings. The module is independent of Minecraft and Hytale APIs.

**Direct project dependencies:** `:common:protocol`.

Run its tests from the repository root with `.\gradlew.bat :common:networking:test`.

See the root [README](../../README.md) for the full module map and dependency graph.