# Central

Central is the runnable Baseline relay service. It accepts authenticated game-server connections over WebSocket, routes chat and events, and provides operator commands. Its application services and ports are in `:central:application`, SQLite persistence is in `:central:sqlite`, and the optional Discord and web-panel adapters are hosted by `:central:bootstrap`.

The `:central:bootstrap` composition root wires `:central:application`, `:central:sqlite`, `:central:discord`, `:central:webpanel`, `:common:networking`, and `:common:protocol`. Shared account operations remain in the central application service and are used by both the console and web panel.

For Minecraft image uploads, central waits for the mapped Discord webhook to accept the attachment before relaying a chat notice with its validated media-proxy URL. Failed uploads or missing proxy URLs do not produce a notice, and Baseline does not host or persist the image.

The web panel is enabled by default at `http://127.0.0.1:80` and can be disabled with `WEB_ADMIN_ENABLED=false` or `--admin-enabled false`. The WebSocket listener defaults to port `25579`. Without OIDC configuration, the panel is unauthenticated but accepts only loopback connections; startup prints this restriction. Configure OIDC to allow non-loopback access. The Settings tab manages the Central Server name and ID, Web Admin and WebSocket ports, WebSocket path, shared favicon/header logo URL, and Discord controls. Saving Central Server settings automatically restarts Central after the response is sent so the listeners and branding are refreshed. Values explicitly assigned through `CENTRAL_SERVER_NAME`, `CENTRAL_SERVER_ID`, `WEB_ADMIN_PORT`, `WEBSOCKET_PORT`, `WEB_ADMIN_LOGO`, `WEBSOCKET_PATH`, or `DISCORD_*` environment variables override the corresponding saved values and disable those panel fields; remove a variable assignment to manage that field in the panel. The bot token is never returned to the browser. The WebSocket path defaults to `/baseline`, and `/` serves connections at the root. Configure the matching WebSocket port and path in each game server's `central_server.url` after changing either listener setting. Global role and channel references use `<central-server-id>/<id>`; `*/<id>` remains accepted as a compatibility alias. The panel binds to loopback by default; `--admin-host 0.0.0.0` is intended only with OIDC authentication. In Compose, `WEB_ADMIN_PUBLISH_ADDRESS` independently controls the host-side published address and defaults to `127.0.0.1`; set it to `0.0.0.0` only when OIDC is configured and network access is intended. The panel does not accept typed command strings.

### Pocket ID OIDC

OIDC is optional. Leave all six required values and the optional viewer group absent or blank to use unauthenticated loopback-only panel access. If any OIDC variable has a value, the complete required configuration is needed and partial or invalid settings stop startup:

| Variable | Purpose |
| --- | --- |
| `ADMIN_OIDC_ISSUER` | Exact issuer URL from Pocket ID's OIDC configuration. |
| `ADMIN_OIDC_DISCOVERY_URL` | Discovery document URL reachable by central. |
| `ADMIN_OIDC_CLIENT_ID` / `ADMIN_OIDC_CLIENT_SECRET` | Confidential client credentials registered in Pocket ID. |
| `ADMIN_OIDC_REDIRECT_URI` | Exact externally visible panel callback URI ending in `/auth/callback`. |
| `ADMIN_OIDC_ALLOWED_GROUPS` | Comma-separated, case-sensitive Pocket ID group names allowed to administer this instance. |
| `ADMIN_OIDC_VIEWER_GROUP` | Optional single, case-sensitive Pocket ID group granted read-only viewer access. |

When configured, the client uses authorization code flow, `client_secret_basic`, S256 PKCE, state and nonce validation, RS256 ID-token signature validation, issuer/audience/expiry validation, and checks the ID token's `groups` claim against the configured groups. Users in `ADMIN_OIDC_ALLOWED_GROUPS` have administrator access; users in the optional `ADMIN_OIDC_VIEWER_GROUP` receive read-only access, and administrator membership takes precedence if a user belongs to both. Baseline requests the `groups` scope automatically. Sessions are opaque, server-side, idle-expiring and capped at 12 hours; cookies are `HttpOnly`, `SameSite=Lax`, and `Secure` when the configured callback uses HTTPS. Actions and logout require a per-session CSRF token and same-origin `Host`/`Origin` validation; viewer actions are rejected server-side. `/health/live` and `/health/ready` remain public; dashboard assets, APIs, and SSE require an authenticated session in one of the configured groups when OIDC is enabled. In local-only mode all panel routes are restricted to loopback instead. The audit log records the verified subject or the local-loopback identity.

When running Central directly with `.\gradlew.bat :central:bootstrap:run`, it reads OIDC and Discord settings from the repository-root `.env` file; process environment variables override matching file values. For a native Central process using the optional Compose Pocket ID provider, set `ADMIN_OIDC_ISSUER=http://localhost:1411`, `ADMIN_OIDC_DISCOVERY_URL=http://localhost:1411/.well-known/openid-configuration`, `POCKET_ID_INTERNAL_APP_URL=http://localhost:1411`, and `ADMIN_OIDC_REDIRECT_URI=http://127.0.0.1:80/auth/callback` in `.env`. Register that exact callback in Pocket ID, then open the panel at `http://127.0.0.1:80`. The `pocket-id` hostname is for Central running inside Compose.

For a disposable local Compose test provider:

1. Copy `example.env` to `.env`. Set `POCKET_ID_ENCRYPTION_KEY` to a unique random value before retaining any Pocket ID data; the Compose fallback is explicitly for disposable local testing only.
2. Start Pocket ID, which is published only on host loopback:

   ```text
   docker compose --profile oidc-test up -d pocket-id
   ```

3. Visit `http://localhost:1411` on the Docker host and complete Pocket ID's first-admin setup. Create a confidential client under **Administration → Clients**, enable PKCE with S256, and register `http://127.0.0.1:<WEB_ADMIN_PORT>/auth/callback` (port 80 by default). Record the client ID and one-time client secret securely. Create a group for panel administrators and, optionally, a separate group for read-only viewers; add the intended users to each.
4. Set the six required `ADMIN_OIDC_*` values in `.env`: use issuer `http://localhost:1411`, discovery URL `http://pocket-id:1411/.well-known/openid-configuration`, the client ID and secret, the exact registered redirect URI, and `ADMIN_OIDC_ALLOWED_GROUPS`. Set each group name to the exact, case-sensitive Pocket ID group **Name** (not its friendly display name); multiple administrator names may be comma-separated. Optionally set `ADMIN_OIDC_VIEWER_GROUP` to one viewer group. Baseline requests the `groups` scope and assigns viewer access when the ID-token `groups` array contains the viewer group but no administrator group. Verify the claim in Pocket ID's OIDC Data Preview. Pocket ID's `INTERNAL_APP_URL` makes token and JWKS URLs reachable from central.
5. Start both services:

   ```text
   docker compose --profile oidc-test up --build -d central pocket-id
   ```

If the Web Admin listener port changes, update the registered callback and `ADMIN_OIDC_REDIRECT_URI` to include that port, then recreate the Compose container so its published mapping matches. The Compose test provider's `APP_URL` must match the browser URL and issuer; Pocket ID's first-admin setup is open to the first visitor, so do not expose this test service outside loopback. Keep the encryption key and OIDC client secret out of source control.

For a public deployment, use Pocket ID's HTTPS `APP_URL` as the issuer, set the exact public panel callback such as `https://admin.example.com/auth/callback`, and register that callback on the client. Configure `ADMIN_OIDC_DISCOVERY_URL` to a central-reachable HTTPS discovery URL; if Pocket ID advertises internal token/JWKS URLs, keep those calls on an isolated private network (the built-in HTTP exception is limited to the `pocket-id:1411` Compose service). Terminate TLS at a trusted reverse proxy, keep the panel backend private, and preserve the original `Host` and `Origin` headers. The panel performs its own OIDC authentication; proxy authentication may be added as defense in depth.

On shutdown, central stops accepting new relay work, drains queued image uploads, sends active WebSocket clients a `1001 Going Away` close frame, and waits for disconnections before stopping the relay. Pending Discord persistence tasks and active geolocation writes are given a bounded drain period before SQLite closes; timed-out work is logged and cancelled rather than left using a closed store.

The panel provides public `GET /health/live` and `GET /health/ready`; readiness returns HTTP `503` until central startup completes. The Docker image probes readiness with its `HEALTHCHECK` when the panel is enabled; with `WEB_ADMIN_ENABLED=false`, the probe is skipped. Dashboard assets, every API, and `/api/events` require an allowlisted OIDC session when OIDC is configured; without OIDC, all routes accept loopback clients only. Administrative actions submitted through the panel are stored in SQLite and listed in its Audit log page or through `GET /api/audit` (latest 200 records, retained for up to 180 days). Records include timestamps, outcomes, the verified Pocket ID `sub` or local-loopback identity, source addresses, and only an allow-listed summary of target identifiers; message content, request details, and credentials are excluded. Audit entries inherit the database's filesystem access controls and backup protections described below.

Discord diagnostics and webhook delivery history are available at `GET /api/discord-diagnostics` and `GET /api/discord-deliveries`. Delivery records are kept in a bounded in-memory history, track pending/retrying/delivered/rejected/failed states and attempt timestamps, and never store message bodies or webhook credentials. Transient webhook failures are retried up to three attempts; permanent Discord permission/access errors include actionable guidance in the admin panel.

Player session history is collected from server status snapshots and stored using Baseline account IDs, server IDs, start/last-seen/end timestamps, and the peer IP address observed by the Minecraft server; Minecraft UUIDs are used only to resolve linked Baseline accounts, and unlinked players are not recorded. Behind a proxy, the observed IP may be the proxy address. Usernames and chat are excluded. Closed session records and their raw IP addresses are retained for up to 180 days after the session ends; active sessions remain until closed. Central startup reconciles sessions left active by a crash using their last-seen timestamp, while server and central shutdowns close active sessions normally. Public session IPs are looked up asynchronously through ipwho.is over HTTPS; private and reserved addresses are not sent. The cache stores only city, region, and country labels/codes and coordinates rounded to 0.1 degrees, and unused cached locations are removed when their last retained session expires. Session data is not exposed as individual records by the web-admin API; player statistics and the world map use aggregate results. SQLite schema upgrades are versioned with `PRAGMA user_version` and applied transactionally at startup; take a backup before upgrading. Existing session timestamps are normalized to a monotonic order before the stricter checks are enabled.

The overview includes unique online-player and registered/connected server counts; the Servers tab shows linked Baseline nicknames without exposing Minecraft IP addresses. The player-statistics page reports live and peak concurrency, first-seen/returning players, period-clipped session durations, joins and active-player trends, and engagement by server. Results support preset ranges or inclusive UTC start/end dates (up to 180 days), plus optional linked-user and server filters. A user filter hides general unique-player and chat/relay aggregates and shows the selected player's current active server and session duration. Chat message counts and recipient fan-out failures are grouped by source server and platform; `<server>-image-share` is included in the corresponding server's totals. Volume metrics are stored as per-minute aggregates for up to 180 days; chat text and private-message contents are never stored in the statistics tables. First-seen means first recorded within the retained history, and active sessions are clipped to the selected period. Deleting a registered server permanently removes its player sessions and relay-volume rows for that server. The `<server>-image-share` suffix is reserved for synthetic metrics and cannot be used for new registered server IDs; if a legacy registered server already owns that ID, its ambiguous historical aggregates are retained under the legacy ID when the base server is deleted. Since these legacy rows do not record their producer, deleting the legacy suffix server later purges all rows under that ID, including any synthetic image-share metrics.

Run the relay traffic monitor throughput benchmark with `.\gradlew.bat :central:bootstrap:jmh`. Results are written to `build/results/jmh/` and include 64-byte and 1,024-byte message payloads; benchmark results are machine/JVM dependent.

## Database security and backups

The SQLite database stores Discord bot and webhook tokens in plaintext because the relay needs them to connect and deliver messages; game-server authentication tokens are stored as hashes. SQLite is not encrypted at rest, so access to the database, its `-wal`/`-shm` sidecars, or a backup is equivalent to access to the stored Discord credentials. Treat the service account, host, and persistent volume as trusted.

On POSIX systems, newly created database directories use owner-only (`0700`) permissions, and the database and existing SQLite sidecars are restricted to owner read/write (`0600`). Existing parent directories are not changed automatically: use a dedicated directory with owner-only access for custom `--database` paths. The Docker image creates `/data` as owner-only for UID `10001`; verify host permissions when using an existing named volume or bind mount, since mounts retain their own permissions.

Protect backups with the same owner-only access controls, keep them out of source control and shared/public storage, and use an encrypted backup destination when required by the deployment. Prefer SQLite's online backup facilities while the service is running; if copying database files directly, stop the service first so the WAL state is consistent. This project does not currently provide database encryption or a secret-manager integration; use an external secret store or envelope encryption if database-file access is outside the trusted boundary.

Start the service and run the relevant Central tests from the repository root:

```powershell
.\gradlew.bat :central:bootstrap:run
.\gradlew.bat :central:application:test :central:sqlite:test :central:discord:test :central:webpanel:test :central:bootstrap:test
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

The relay is available at `ws://localhost:25579/baseline` by default; the panel listens on port `80` and is published only on host loopback by default. `WEB_ADMIN_PUBLISH_ADDRESS` controls the host-side published address; set it to `0.0.0.0` in `.env` to allow access from other machines when OIDC is configured, then recreate the container. `WEB_ADMIN_PORT` and `WEBSOCKET_PORT` set the listener ports and override saved settings; Compose publishes matching host ports. Without a complete OIDC configuration, Central forces the container admin listener to loopback, so changing the published address alone does not permit remote panel access. For internet-facing deployments, terminate TLS at a trusted reverse proxy and firewall the backend port; do not expose the unencrypted admin port directly to the internet. Set `WEB_ADMIN_ENABLED=false` to disable the panel (the Docker health check adapts automatically). `DISCORD_*`, `WEB_ADMIN_PORT`, `WEBSOCKET_PORT`, `WEB_ADMIN_LOGO`, `WEBSOCKET_PATH`, `CENTRAL_SERVER_NAME`, and `CENTRAL_SERVER_ID` values in `.env` override saved values per field and disable the corresponding panel controls; remove a variable assignment to manage that field in the panel instead. Unassigned fields remain editable and save to SQLite. Saving Central Server settings restarts Central automatically. If you change a listener port through the panel while running under Compose, recreate the container with a published mapping targeting the new port. SQLite data is stored at `/data/baseline.sqlite` in the persistent `baseline-data` volume. Stop the service with `docker compose down`; the named volume is retained. Use `docker compose down --volumes` only when you intend to delete the database.

The container defaults to UID/GID `10001:10001`. If you replace the named volume with a host bind mount, set `PUID` and `PGID` in `.env` to the numeric owner of the host data directory (for example, check it with `stat -c '%u:%g' /path/to/data` on Linux). The container runs as those IDs and can then create the database without broadening directory permissions. Existing mounts keep their current ownership, so either match those IDs or change the directory owner before restarting. For a direct `docker run` with a bind mount, pass the matching IDs with `--user <uid>:<gid>`.

For a one-off Docker run instead, set the published host ports manually, then build and run the image from the repository root:

```text
docker build -t baseline-central .
docker run --rm -it --name baseline-central -p 25579:25579 -p 127.0.0.1:80:80 -v baseline-data:/data --env-file .env baseline-central --host 0.0.0.0 --admin-host 0.0.0.0 --database /data/baseline.sqlite
```

In this one-off command, `--env-file .env` supplies optional OIDC, Discord, and listener-port settings. Without a complete OIDC configuration, Central forces the container admin listener to loopback, so the published host port cannot reach it; use a native run for local-only unauthenticated access or configure OIDC for container access. The command maps the panel to host loopback by default; to allow LAN or reverse-proxy access with OIDC, replace `127.0.0.1:80:80` with `<host-ip>:80:80` or `80:80`. For internet-facing deployments, terminate TLS at a trusted reverse proxy and firewall the backend port rather than exposing the unencrypted panel directly. Update the two `-p` listener mappings to match `WEB_ADMIN_PORT` and `WEBSOCKET_PORT` in `.env`.

See the primary [README](../../../README.md) for configuration, account-management commands, and deployment guidance.