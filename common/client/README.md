# Common Client Features

Gradle module `:common:client` contains loader-independent client presentation and media features: chat rendering policies, mention completion helpers, image/link previews, and clipboard image preparation. It contains no Fabric, NeoForge, Minecraft, or Hytale APIs.

**Direct project dependencies:** `:common:networking` and `:common:protocol`.

Run unit tests with `.\gradlew.bat :common:client:test`; run its media-preparation benchmarks with `.\gradlew.bat :common:client:jmh`.

See the root [README](../../README.md) for the full module map and dependency graph.