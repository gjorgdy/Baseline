# Central Console Client

Gradle module `:central:console` contains the standalone `MinecraftServerClient` WebSocket console client. It is separate from `:central:bootstrap`, which only starts the Central server.

**Direct project dependencies:** `:common:gameserver`, `:common:networking`, and `:common:protocol`.

Run the console client from the repository root with `.\gradlew.bat :central:console:cli`. It reads `config/baseline-client.json`; use `.\gradlew.bat :central:console:run` for the standard application task.

See the [Central Bootstrap guide](../bootstrap/README.md) for the central server entrypoint.
