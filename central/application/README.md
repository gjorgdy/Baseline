# Central Application

Gradle module `:central:application` contains Central's use cases, domain services, and ports: account and role operations, server/channel registry services, the `AccountRepository` persistence contract, and the admin-panel service API. It does not own SQLite implementation details or the runnable service entrypoint.

**Direct project dependencies:** `:common:protocol`.

Run its tests from the repository root with `.\gradlew.bat :central:application:test`.

See the root [README](../../README.md) for the full module map and dependency graph, and the [Central operations guide](../../.docs/modules/central/README.md) for setup details.