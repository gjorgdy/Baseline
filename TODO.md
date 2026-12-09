# TODO

This backlog is based on a repository-wide review of the relay, protocol, account storage, Discord integration, web admin, Minecraft adapters, build, and project documentation. Items are ordered by risk and operational impact; each includes evidence and a suggested completion outcome.

## P1 — Reliability and exposure limits

- [x] **Bound unauthenticated WebSocket connections.** `BaselineServer` now caps pending and active sockets at 100, closes clients that do not send `HELLO` within 10 seconds, and logs timeout/limit rejections; integration tests cover idle timeouts, over-limit rejection, and permit release after disconnect.

## P2 — Security and interoperability

- [x] **Bound live admin event streams.** `/api/events` is limited to 16 concurrent subscribers with a fixed-size executor; excess subscribers receive HTTP 503 before an event stream is opened, and permits are released when streams end.
- [ ] **Protect state-changing admin requests against browser-origin attacks.** The panel intentionally binds to loopback and has no login, but `AdminPanel` does not validate `Host` or `Origin` for `/api/action`. Add an explicit same-origin/CSRF defense and tests for foreign origins and host headers; preserve the loopback-only deployment model.
- [x] **Complete and normalize the `STATUS` wire contract.** `STATUS` now emits lower snake-case fields, while central accepts the previous camelCase fields for compatibility; `PROTOCOL.md` documents the frame direction, fields, constraints, and compatibility behavior, with contract tests for both wire shapes.
- [ ] **Validate preview downloads against the address actually contacted.** `client/src/main/java/eu/hexasis/baseline/client/chat/ImageCache.java` validates DNS results in `validateRemoteUri`, then `HttpURLConnection` resolves the hostname again when opening the connection. Ensure the connected peer is one of the validated public addresses and retain validation across redirects; cover blocked address ranges and redirects in tests.
- [ ] **Exercise the relay through real WebSocket integration tests.** Current central tests cover protocol helpers and selected image-routing behavior, but there is no test of `BaselineServer` socket registration and routing. Add deterministic tests for missing/invalid credentials, duplicate server IDs, allowed and rejected channels, disconnect cleanup, and malformed/oversized frames.

## P2 — Build, compatibility, and scale

- [ ] **Run the complete module matrix in CI.** `.github/workflows/central-docker.yml` runs `:central:build` and builds the image, so it does not run other modules' unit tests or compile the Fabric/NeoForge artifacts. Add a root/module build-and-test job that covers `core`, `client`, `discord`, `web-admin`, `minecraft:shared`, `minecraft:fabric`, and `minecraft:neoforge`.
- [ ] **Avoid one Discord slash command per registered server.** `discord/src/main/java/eu/hexasis/baseline/discord/AdminCommands.java` refuses to register commands when the per-server roots plus the two fixed roots exceed Discord's 100-command limit. Replace per-server roots with a shared command and server autocomplete/selection so command management continues to work as the network grows.
- [ ] **Define at-rest handling for Discord webhook credentials.** `central/src/main/java/eu/hexasis/baseline/central/stores/AccountDatabaseSchema.java` stores `webhook_token` as plaintext, unlike the hashed Minecraft server tokens. Restrict database and backup permissions, document the trust boundary, and consider an external secret store or envelope encryption if protection from database-file access is required.
- [ ] **Align Java requirements across the guides.** The root `README.md` says JDK 25+ is required to build and run the project, while `minecraft/neoforge/README.md` says Java 21 is required. Distinguish the build toolchain requirement from each mod's supported runtime and test the documented combinations.
- [ ] **Align the published license metadata.** `LICENSE` is MIT, but `minecraft/neoforge/src/main/resources/META-INF/neoforge.mods.toml` declares `All Rights Reserved`. Confirm the intended license and make the loader metadata consistent with the repository license.

## P3 — Maintainability and operations

- [ ] **Add versioned SQLite migrations and a backup/restore procedure.** `central/src/main/java/eu/hexasis/baseline/central/stores/AccountDatabaseSchema.java` creates the current tables with `IF NOT EXISTS` but has no explicit schema-version/migration path. Introduce ordered, repeatable migrations and verify that an existing database can be backed up and restored across upgrades.
- [ ] **Split high-responsibility classes into cohesive units.** Start with `central/src/main/java/eu/hexasis/baseline/central/BaselineServer.java` (982 lines: lifecycle, console commands, socket registration, routing, and upload handling), then review `central/src/main/java/eu/hexasis/baseline/central/stores/AccountService.java`, `central/src/main/java/eu/hexasis/baseline/central/stores/AccountStore.java`, and `client/src/main/java/eu/hexasis/baseline/client/connection/RelayConnection.java`. Preserve behavior with focused tests while extracting one responsibility at a time.
- [ ] **Centralize dependency versions and automate dependency health checks.** Versions are repeated across module build files (including different Gson versions), and the repository has no Gradle lockfiles or dependency-scanning workflow. Use a version catalog/constraints, enable locking where reproducible builds require it, and add an automated vulnerability/update review.