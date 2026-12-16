# Central SQLite Adapter

Gradle module `:central:sqlite` implements the Central application persistence ports with SQLite. It owns database schema creation, SQLite repositories, and the provider used by the bootstrap composition root; SQLite JDBC is a runtime dependency.

**Direct project dependencies:** `:central:application`.

Run its tests from the repository root with `.\gradlew.bat :central:sqlite:test`.

See the root [README](../../README.md) for the full module map and dependency graph.