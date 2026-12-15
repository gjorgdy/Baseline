# Vanilla-client compatibility

This guide records the supported server versions and the manual check for joining a Baseline-modded server with a vanilla client. A vanilla client must use the matching Minecraft version and must not have Fabric, NeoForge, or Baseline installed.

## Version matrix

| Server adapter | Minecraft | Loader | Loader API | Java runtime |
| --- | --- | --- | --- | --- |
| Fabric | 26.3 | Fabric Loader 0.20.1 | Fabric API 0.167.0+26.3 | 25 or newer |
| NeoForge | 1.21.1 | NeoForge 21.1.268 | — | 21 or newer |

The version values are from `gradle/libs.versions.toml` and the loader metadata. Running Gradle from the repository root requires JDK 25 or newer, including when building NeoForge.

## Reproducible local join check

Run the following procedure separately for each row in the version matrix:

1. Install the exact Minecraft version in a vanilla client profile. Confirm the profile has no Fabric/NeoForge loader and no Baseline mod.
2. Build the server adapter from the repository root:

   ```powershell
   .\gradlew.bat :minecraft:fabric:build
   ```

   For NeoForge, use `:minecraft:neoforge:build` instead.
3. Start the matching development server once with `:minecraft:fabric:runServer` or `:minecraft:neoforge:runServer` so it creates its run directory and `eula.txt`. If the EULA is not accepted, the server should exit; review Minecraft's EULA and set `eula=true` yourself only if you accept it. If the server starts, stop it with Ctrl+C before continuing.
4. In that server's `server.properties`, bind `server-ip=127.0.0.1`. For an isolated local test without account authentication, set `online-mode=false`; never expose an offline-mode server to an untrusted network. Alternatively, leave online mode enabled and use an authenticated vanilla client.
5. Start the matching server task again and wait for the server-ready message. In the vanilla client, use Direct Connection to join `127.0.0.1`.
6. Confirm the client reaches the world, can send and receive ordinary chat, and can disconnect and reconnect. Check the server log for errors during login and normal play.
7. To cover optional Baseline functionality, configure the server to connect to the central service as described in the primary README, then repeat the join. Baseline-only client features (such as image sharing and rich media previews) are expected to be unavailable in the vanilla client; their absence must not prevent login or ordinary play. Confirm the client remains connected while normal server/relay events occur.

Use the adapter-specific run directory: `minecraft/fabric/run` or `minecraft/neoforge/run`. The run-server tasks create or modify files there; use a disposable development world for this check.

## Current verification record

| Check | Result |
| --- | --- |
| `:minecraft:fabric:build` | Passed |
| `:minecraft:neoforge:build` | Passed |
| Adapter unit tests | Passed (`:minecraft:fabric:test` and `:minecraft:neoforge:test`) |
| Vanilla client joins | Not run: matching vanilla clients are not installed in the current environment |

The NeoForge runtime check also requires the EULA to be accepted in its run directory; it has not been accepted in the current environment. Vanilla-client runtime checks were not possible in this environment, so the changes described elsewhere do not establish join compatibility. Complete and record the live join checks before treating vanilla-client compatibility as verified.