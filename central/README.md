# Central

`central` is the runnable Baseline relay service. It accepts Minecraft client connections over WebSocket, routes chat and events, manages account persistence in SQLite, and provides operator commands. It also hosts the optional Discord integration, console client, and the `web-admin` module.

The application composes `core`, `client`, `discord`, and `web-admin`; shared account operations remain in the central account service and are used by both the console and web panel.

The web panel is enabled by default at `http://127.0.0.1:25580` (override its local port with `--admin-port`). It is intentionally loopback-only and has no separate login, so do not expose its port publicly; use a trusted SSH tunnel for remote access. Dedicated forms provide the central console account/chat/event operations and Discord account/channel/role administration; the panel does not accept typed command strings.

Start the service and run its unit tests from the repository root:

```powershell
.\gradlew.bat :central:run
.\gradlew.bat :central:test
```

## Docker

Build the image from the repository root:

```powershell
docker build -t baseline-central .
```

Run the relay with a persistent SQLite database and an interactive console:

```powershell
docker run --rm -it --name baseline-central -p 25579:25579 -v baseline-data:/data baseline-central
```

The container listens on `0.0.0.0:25579`; the published port is available at `ws://localhost:25579/baseline`. Its database is stored at `/data/baseline.sqlite` in the `baseline-data` volume. Use `--env-file .env` to pass optional Discord settings into the container. Keep the terminal attached to enter operator commands; use `Ctrl+C` to stop the service.

See the primary [README](../README.md) for configuration, account-management commands, and deployment guidance.