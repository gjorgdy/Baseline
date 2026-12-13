# Central

`central` is the runnable Baseline relay service. It accepts Minecraft client connections over WebSocket, routes chat and events, manages account persistence in SQLite, and provides operator commands. It also hosts the optional Discord integration, console client, and the `web-admin` module.

The application composes `core`, `client`, `discord`, and `web-admin`; shared account operations remain in the central account service and are used by both the console and web panel.

For Minecraft image uploads, central waits for the mapped Discord webhook to accept the attachment before relaying a chat notice with its validated media-proxy URL. Failed uploads or missing proxy URLs do not produce a notice, and Baseline does not host or persist the image.

The web panel is enabled by default at `http://127.0.0.1:25580` (override its local port with `--admin-port`). It is intentionally loopback-only and has no separate login, so do not expose its port publicly; use a trusted SSH tunnel for remote access. Dedicated forms provide the central console account/chat/event operations and Discord account/channel/role administration; the panel does not accept typed command strings.

The panel provides `GET /health/live` and `GET /health/ready`; readiness returns HTTP `503` until central startup completes. The Docker image probes readiness with its `HEALTHCHECK`. Administrative actions submitted through the panel are stored in SQLite and listed in its Audit log page or through `GET /api/audit` (latest 200 records, retained for up to 180 days). Records include timestamps, outcomes, source addresses, and only an allow-listed summary of target identifiers; message content, request details, and credentials are excluded. Because the panel has no authentication, the recorded operator identity is `unauthenticated`; the source address is the only available request attribution. Audit entries inherit the database's filesystem access controls and backup protections described below.

Player session history is collected from server status snapshots and stored using Baseline account IDs, server IDs, start/last-seen/end timestamps, and the peer IP address observed by the Minecraft server; Minecraft UUIDs are used only to resolve linked Baseline accounts, and unlinked players are not recorded. Behind a proxy, the observed IP may be the proxy address. Usernames and chat are excluded. Closed session records and their raw IP addresses are retained for up to 180 days after the session ends; active sessions remain until closed. Central startup reconciles sessions left active by a crash using their last-seen timestamp, while server and central shutdowns close active sessions normally. Public session IPs are looked up asynchronously through ipwho.is over HTTPS; private and reserved addresses are not sent. The cache stores only city, region, and country labels/codes and coordinates rounded to 0.1 degrees, and unused cached locations are removed when their last retained session expires. Session data is not exposed as individual records by the web-admin API; player statistics and the world map use aggregate results. The session table schema now includes `ip_address`; before upgrading an existing database, manually drop/reset `player_sessions` because no migration is performed.

The player-statistics page reports live and peak concurrency, active/first-seen/returning players, period-clipped session durations, joins and active-player trends, and engagement by server. Results can be filtered by a linked Baseline user and server. It also reports chat message counts and recipient fan-out failures grouped by source server and platform; these volume metrics remain aggregate when a user filter is selected. Volume metrics are stored as per-minute aggregates for up to 180 days; chat text and private-message contents are never stored in the statistics tables. First-seen means first recorded within the retained history, and active sessions contribute through the current query time.

## Database security and backups

The SQLite database stores Discord webhook tokens in plaintext because the relay needs them to deliver messages; Minecraft server authentication tokens are stored as hashes. SQLite is not encrypted at rest, so access to the database, its `-wal`/`-shm` sidecars, or a backup is equivalent to access to the stored webhook credentials. Treat the service account, host, and persistent volume as trusted.

On POSIX systems, newly created database directories use owner-only (`0700`) permissions, and the database and existing SQLite sidecars are restricted to owner read/write (`0600`). Existing parent directories are not changed automatically: use a dedicated directory with owner-only access for custom `--database` paths. The Docker image creates `/data` as owner-only for UID `10001`; verify host permissions when using an existing named volume or bind mount, since mounts retain their own permissions.

Protect backups with the same owner-only access controls, keep them out of source control and shared/public storage, and use an encrypted backup destination when required by the deployment. Prefer SQLite's online backup facilities while the service is running; if copying database files directly, stop the service first so the WAL state is consistent. This project does not currently provide database encryption or a secret-manager integration; use an external secret store or envelope encryption if database-file access is outside the trusted boundary.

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