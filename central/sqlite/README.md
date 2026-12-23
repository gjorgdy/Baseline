# Central SQLite Adapter

Gradle module `:central:sqlite` implements the Central application persistence ports with SQLite. It owns the versioned schema migrations, SQLite repositories, and the provider used by the bootstrap composition root; SQLite JDBC is a runtime dependency. The repository also supports an isolated in-memory database for tests and the Central web-panel demo. Database upgrades are recorded with `PRAGMA user_version`, applied as ordered transactions, and checked for foreign-key consistency before the version is committed. A startup migration upgrades existing identity and server-platform schemas, and normalizes legacy player-session timestamps before enforcing the current checks. Back up the SQLite database before deploying an application release that changes the schema.

**Direct project dependencies:** `:central:application`.

Run its tests from the repository root with `.\gradlew.bat :central:sqlite:test`.

See the root [README](../../README.md) for the full module map and dependency graph.