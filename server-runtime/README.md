# Server Runtime

`server-runtime` contains game-neutral Baseline lifecycle orchestration for server integrations. It owns relay lifecycle, periodic status publication, profile and whitelist decisions, offline-cache fallback, and revocation handling through the `ServerRuntimeHost` contract.

Minecraft adapters use this module through `minecraft:shared`; Hytale uses the same runtime through `hytale:server`. Platform APIs, thread scheduling, configuration persistence, chat presentation, and player enforcement remain in each host adapter.

## Development

Run the focused unit tests from the repository root:

```powershell
.\gradlew.bat :server-runtime:test
```

The host-facing code depends on `client` for shared relay, configuration, and whitelist services and on `core` for protocol models. New tests use the `VCS-UT-HYT-###` TestID convention when covering Hytale admission behavior.