# Hytale Server Plugin

The `hytale:server` module provides a server-side Baseline plugin for Hytale 0.8.3. It uses Hytale's asynchronous access provider for login-time whitelist checks and its server chat, player lifecycle, and world APIs for relay chat, events, status, presence, and profile synchronization.

The plugin depends directly on the game-neutral `:common:gameserver` runtime, which uses the `:common:networking` and `:common:protocol` libraries. Its packaged JAR contains Baseline's runtime dependencies but does not bundle the Hytale server API, server JAR, or assets.

## Supported scope

- Authenticated relay connection and server-side configuration.
- Cross-server chat and supported server events through native player messaging.
- Server status and player presence.
- Hytale UUID account links, profile updates, whitelist snapshots, pre-join checks, revocation, and cached access decisions while Central is unavailable.
- Hytale identities are separate from Minecraft identities. Existing protocol-version-7 clients are not compatible; update Central and connected game integrations together.

Private messages, custom client UI, mention completion, image uploads, and media previews are not implemented for Hytale. The server API does not expose a client-mod integration for those features; nickname and role-color changes are synchronized as profile data but cannot rename the native Hytale player display.

## Build and tests

Use JDK 25 or newer. From the repository root:

```powershell
.\gradlew.bat :hytale:server:build
.\gradlew.bat :hytale:server:test :common:gameserver:test :common:protocol:test :central:application:test :central:sqlite:test :central:discord:test :central:webpanel:test :central:bootstrap:test
```

The Hytale API is pinned as a `compileOnly` dependency (`com.hypixel.hytale:Server:0.8.3`) from Hytale's release Maven repository. No server JAR or assets need to be copied into the repository to build or run unit tests.

## Configure a Hytale server

1. Register a server in Central and save its access token. The first authenticated connection binds that token to the Hytale platform; a later connection that claims Minecraft with the same token is rejected.
2. Put `baseline-hytale-server-0.1.0.jar` in the Hytale server's mods directory and start the server once.
3. In the plugin data directory, edit `config.json5`: set `central_server.url`, `central_server.access_token`, and the `whitelist` options. Keep `platform` set to `hytale`; it is generated as `hytale` by default.
4. Restart the server. With the default whitelist enabled, players need a linked Hytale UUID and the configured whitelist role. Use `/baseline account link-hytale` to link a Discord user and Hytale UUID, then assign that Discord user the mapped role.

The configuration also supports `whitelist.server_id` for a different role scope and `whitelist.role_id` for a role other than `whitelist`. Credentials and player cache data stay in the plugin's data directory and should not be committed.

## Local development server

Install Hytale through its official launcher and locate the matching `HytaleServer.jar` and `Assets.zip`. Create `hytale/run/.env` with their absolute paths; do not copy either file into this repository:

```dotenv
HYTALE_SERVER_JAR=C:\path\to\HytaleServer.jar
HYTALE_ASSETS_ZIP=C:\path\to\Assets.zip
```

Then run from the repository root:

```powershell
.\gradlew.bat :hytale:server:runHytaleServer
```

The task builds the plugin JAR, launches the local server with the module's `build\libs` directory as its mods path, and uses `hytale/run` as its working directory. Gradle properties (`-PhytaleServerJar=... -PhytaleAssetsZip=...`) or process environment variables override values from `.env`. Hytale account authentication and any first-run server setup are performed by the official server; complete those steps according to Hytale's instructions.