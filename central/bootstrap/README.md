# Central Bootstrap

Gradle module `:central:bootstrap` is the runnable composition root. Its `Main` entrypoint creates the SQLite repository, wires the account service, relay, Discord adapter, and web panel, and starts the Central service. The distribution keeps the executable name `central`.

**Direct project dependencies:** `:central:application`, `:central:sqlite`, `:central:discord`, `:central:webpanel`, `:common:networking`, and `:common:protocol`.

Run `.\gradlew.bat :central:bootstrap:runWebPanelDemo` to open a local web-panel demo with 288 sample players, 12 simulated Minecraft servers, sample world-map locations, Discord-linked accounts and channel/role mappings, a simulated Discord bot, and audit entries. The demo uses an in-memory database, reserves only documentation IP addresses for its map data, binds only to loopback (web panel port `8080`, relay port `25580`), and makes no Discord or external profile connections; all sample data disappears when the process stops.

Run Central with `.\gradlew.bat :central:bootstrap:run`; run its tests with `.\gradlew.bat :central:bootstrap:test`.

Build the standalone Central release JAR with `.\gradlew.bat :central:bootstrap:releaseJar`; it is written to `central/bootstrap/build/libs/baseline-central-<version>.jar` (the shared SemVer value in the root `gradle.properties`). GitHub Releases also include Fabric, NeoForge, and Hytale JARs, and publish the Central image to GHCR when the version is bumped on `master`; see the root [release guide](../../README.md#releases) and [changelog](../../CHANGELOG.md).

Run the standalone JAR with Java 21 or newer and the same options as the `central` launcher, for example: `java --enable-native-access=ALL-UNNAMED -jar central/bootstrap/build/libs/baseline-central-0.1.0.jar --database data/baseline.sqlite`.

See the [Central operations guide](../../.docs/modules/central/README.md) and root [README](../../README.md).