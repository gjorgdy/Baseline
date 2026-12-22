# Common Protocol

Gradle module `:common:protocol` owns Baseline's platform-neutral wire models, JSON codecs, validation, and protocol versioning. It contains no game, transport, persistence, or user-interface APIs. The module defines bounded Discord guild emoji snapshot frames and the validated Twemoji URL mapping used for rendering and Discord chat round-trips.

**Dependencies:** none between project modules; Gson is exposed for JSON protocol values.

Run its tests from the repository root with `.\gradlew.bat :common:protocol:test`.

See the root [README](../../README.md) for the full module map and dependency graph, and [PROTOCOL.md](../../.docs/PROTOCOL.md) for wire formats.