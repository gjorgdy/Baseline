# Central Bootstrap

Gradle module `:central:bootstrap` is the runnable composition root. Its `Main` entrypoint creates the SQLite repository, wires the account service, relay, Discord adapter, and web panel, and starts the Central service. The distribution keeps the executable name `central`. It does not include the standalone console client.

**Direct project dependencies:** `:central:application`, `:central:sqlite`, `:central:discord`, `:central:webpanel`, `:common:networking`, and `:common:protocol`.

Run Central with `.\gradlew.bat :central:bootstrap:run`; run its tests with `.\gradlew.bat :central:bootstrap:test`. The standalone Minecraft console client is in `:central:console` and runs with `.\gradlew.bat :central:console:cli`.

See the [Central operations guide](../../.docs/modules/central/README.md) and root [README](../../README.md).