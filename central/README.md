# Central

`central` is the runnable Baseline relay service. It accepts Minecraft client connections over WebSocket, routes chat and events, manages account persistence in SQLite, and provides operator commands. It also hosts the optional Discord integration and the console client.

The application composes `core`, `client`, and `discord`; the Discord adapter contract keeps Discord integration code separate from central persistence implementation.

Start the service and run its unit tests from the repository root:

```powershell
.\gradlew.bat :central:run
.\gradlew.bat :central:test
```

See the primary [README](../README.md) for configuration, account-management commands, and deployment guidance.