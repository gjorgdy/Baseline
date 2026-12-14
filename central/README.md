# Central

`central` is the runnable Baseline relay service. It accepts Minecraft client connections over WebSocket, routes chat and events, manages account persistence in SQLite, and provides operator commands. It also hosts the optional Discord integration, console client, and the `web-admin` module.

The application composes `core`, `client`, `discord`, and `web-admin`; shared account operations remain in the central account service and are used by both the console and web panel.

For Minecraft image uploads, central waits for the mapped Discord webhook to accept the attachment before relaying a chat notice with its validated media-proxy URL. Failed uploads or missing proxy URLs do not produce a notice, and Baseline does not host or persist the image.

The web panel is enabled by default at `http://127.0.0.1:25580` (override its port with `--admin-port`). Its Settings tab stores Discord integration credentials and the relay WebSocket path in SQLite; the bot token is never returned to the browser. The path defaults to `/baseline`, and `/` serves connections at the root. Configure the matching path in each Minecraft server's `central_server.url`; settings changes take effect after a central restart. The panel has no separate login and binds to loopback by default; `--admin-host 0.0.0.0` is intended only for container deployments that publish the port on host loopback, as in the Compose configuration below. Do not expose its port publicly; use a trusted SSH tunnel for remote access. The panel does not accept typed command strings.

On shutdown, central stops accepting new relay work, drains queued image uploads, sends active WebSocket clients a `1001 Going Away` close frame, and waits for disconnections before stopping the relay. Pending Discord persistence tasks and active geolocation writes are given a bounded drain period before SQLite closes; timed-out work is logged and cancelled rather than left using a closed store.

The panel provides `GET /health/live` and `GET /health/ready`; readiness returns HTTP `503` until central startup completes. The Docker image probes readiness with its `HEALTHCHECK`. Administrative actions submitted through the panel are stored in SQLite and listed in its Audit log page or through `GET /api/audit` (latest 200 records, retained for up to 180 days). Records include timestamps, outcomes, source addresses, and only an allow-listed summary of target identifiers; message content, request details, and credentials are excluded. Because the panel has no authentication, the recorded operator identity is `unauthenticated`; the source address is the only available request attribution. Audit entries inherit the database's filesystem access controls and backup protections described below.

Discord diagnostics and webhook delivery history are available at `GET /api/discord-diagnostics` and `GET /api/discord-deliveries`. Delivery records are kept in a bounded in-memory history, track pending/retrying/delivered/rejected/failed states and attempt timestamps, and never store message bodies or webhook credentials. Transient webhook failures are retried up to three attempts; permanent Discord permission/access errors include actionable guidance in the admin panel.

Player session history is collected from server status snapshots and stored using Baseline account IDs, server IDs, start/last-seen/end timestamps, and the peer IP address observed by the Minecraft server; Minecraft UUIDs are used only to resolve linked Baseline accounts, and unlinked players are not recorded. Behind a proxy, the observed IP may be the proxy address. Usernames and chat are excluded. Closed session records and their raw IP addresses are retained for up to 180 days after the session ends; active sessions remain until closed. Central startup reconciles sessions left active by a crash using their last-seen timestamp, while server and central shutdowns close active sessions normally. Public session IPs are looked up asynchronously through ipwho.is over HTTPS; private and reserved addresses are not sent. The cache stores only city, region, and country labels/codes and coordinates rounded to 0.1 degrees, and unused cached locations are removed when their last retained session expires. Session data is not exposed as individual records by the web-admin API; player statistics and the world map use aggregate results. The session table schema now includes `ip_address`; before upgrading an existing database, manually drop/reset `player_sessions` because no migration is performed.

The overview includes unique online-player and registered/connected server counts; the Servers tab shows linked Baseline nicknames without exposing Minecraft IP addresses. The player-statistics page reports live and peak concurrency, first-seen/returning players, period-clipped session durations, joins and active-player trends, and engagement by server. Results support preset ranges or inclusive UTC start/end dates (up to 180 days), plus optional linked-user and server filters. A user filter hides general unique-player and chat/relay aggregates and shows the selected player's current active server and session duration. Chat message counts and recipient fan-out failures are grouped by source server and platform; `<server>-image-share` is included in the corresponding server's totals. Volume metrics are stored as per-minute aggregates for up to 180 days; chat text and private-message contents are never stored in the statistics tables. First-seen means first recorded within the retained history, and active sessions are clipped to the selected period.

Run the relay traffic monitor throughput benchmark with `.\gradlew.bat :central:jmh`. Results are written to `build/results/jmh/` and include 64-byte and 1,024-byte message payloads; benchmark results are machine/JVM dependent.

## Database security and backups

The SQLite database stores Discord bot and webhook tokens in plaintext because the relay needs them to connect and deliver messages; Minecraft server authentication tokens are stored as hashes. SQLite is not encrypted at rest, so access to the database, its `-wal`/`-shm` sidecars, or a backup is equivalent to access to the stored Discord credentials. Treat the service account, host, and persistent volume as trusted.

On POSIX systems, newly created database directories use owner-only (`0700`) permissions, and the database and existing SQLite sidecars are restricted to owner read/write (`0600`). Existing parent directories are not changed automatically: use a dedicated directory with owner-only access for custom `--database` paths. The Docker image creates `/data` as owner-only for UID `10001`; verify host permissions when using an existing named volume or bind mount, since mounts retain their own permissions.

Protect backups with the same owner-only access controls, keep them out of source control and shared/public storage, and use an encrypted backup destination when required by the deployment. Prefer SQLite's online backup facilities while the service is running; if copying database files directly, stop the service first so the WAL state is consistent. This project does not currently provide database encryption or a secret-manager integration; use an external secret store or envelope encryption if database-file access is outside the trusted boundary.

Start the service and run its unit tests from the repository root:

```powershell
.\gradlew.bat :central:run
.\gradlew.bat :central:test
```

## Docker Compose

From the repository root, copy `example.env` to `.env` and set the host ports if needed. In PowerShell, create the file with:

```powershell
Copy-Item example.env .env
```

Build and start the central relay with:

```text
docker compose up --build -d
```

Follow the service output and attach to its interactive operator console with:

```text
docker compose logs -f central
docker compose attach central
```

The relay is available at `ws://localhost:25579/baseline` by default; the admin panel is available at `http://127.0.0.1` (host port 80 by default). Set `WEB_ADMIN_PORT` and `WEBSOCKET_PORT` in `.env` to select other host ports. Configure the WebSocket path and Discord integration in the panel Settings tab, then restart central to apply changes. For an existing Compose installation, any legacy `DISCORD_*` values in `.env` are imported once when the database has no settings yet; after that, SQLite settings take precedence. Compose binds the unauthenticated panel to all container interfaces but publishes it only on host loopback; do not change that host binding or expose the panel through a public reverse proxy. SQLite data is stored at `/data/baseline.sqlite` in the persistent `baseline-data` volume. Stop the service with `docker compose down`; the named volume is retained. Use `docker compose down --volumes` only when you intend to delete the database.

For a one-off Docker run instead, set the published host ports manually, then build and run the image from the repository root:

```text
docker build -t baseline-central .
docker run --rm -it --name baseline-central -p 25579:25579 -p 127.0.0.1:80:25580 -v baseline-data:/data --env-file .env baseline-central --host 0.0.0.0 --port 25579 --admin-host 0.0.0.0 --admin-port 25580 --database /data/baseline.sqlite
```

In this one-off command, `--env-file .env` supports importing legacy Discord settings on the first launch; configure Discord in the Settings tab afterward. The `WEB_ADMIN_PORT` and `WEBSOCKET_PORT` variables are applied by Compose and do not alter manual `docker run` port mappings.

See the primary [README](../README.md) for configuration, account-management commands, and deployment guidance.