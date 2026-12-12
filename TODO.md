# TODO

Open work is ordered by priority, then estimated effort. Each item describes an observable outcome for completion.

## P1 — Compatibility and chat notifications

- [ ] **[P1 · M] Verify vanilla-client joinability on modded servers.** Test vanilla clients joining both Fabric and NeoForge servers with Baseline installed. Fix only reproduced incompatibilities, and verify optional Baseline features fail gracefully when a joining player does not have the client mod.
- [x] **[P1 · M] Add linked-account mention completion and notifications.** Suggest known linked Baseline accounts when typing `@`, convert selected Baseline tags to Discord user pings only through an explicit allowlisted notification path, and prevent unintended `@everyone`, role, or unrelated-user notifications.

## P2 — Relay quality and chat features

- [ ] **[P2 · M] Move mention autocomplete queries to the server.** Replace full linked-user directory snapshots sent to clients with a request/response flow: clients send a bounded name prefix, central searches linked accounts and returns a capped set of suggestions, and clients retain only suggestion display and insertion. Validate and rate-limit queries, and cover matching, empty results, malformed input, and limits with protocol and service tests.
- [ ] **[P2 · M] Measure and optimize relay processing latency.** Instrument server-side message processing and enqueue/relay overhead separately from network transit. Report processing percentiles, optimize against measured bottlenecks toward sub-millisecond processing where practical, and verify changes do not lose or reorder messages; do not make an end-to-end latency guarantee.
- [ ] **[P2 · M] Audit for reproducible bugs and add regression fixes.** Time-box a focused review of relay, protocol, Discord, admin, and Minecraft-loader behavior. The current review has found no confirmed defect; reproduce and document any finding before adding a specific fix, with a regression test for each confirmed bug.
- [x] **[P2 · L] Add cross-server `/tell` and `/whisper` commands.** Let players send private messages to players online on any Baseline-connected game server. Suggest recipients from the online players across connected servers, and deliver messages only while both players are online.
- [x] **[P2 · L] Support round-trip Discord emoji and stickers in Minecraft chat.** Support sending and displaying Discord emoji/sticker content between Minecraft and Discord using escaped inline markers within the existing text `CHAT` contract. Validate markers safely, preserve readable fallback for unsupported content, and cover both directions with regression tests.
- [ ] **[P2 · L] Migrate the web panel to React and Vite.** Build a React single-page app with Vite and bundle its generated assets into the existing `web-admin` resources. Keep Java `AdminPanel` serving the UI and preserve existing same-origin JSON endpoints, event streams, and deployment behavior.

## P3 — Data operations

- [ ] **[P3 · L] Add versioned SQLite migrations and a backup/restore procedure.** `central/src/main/java/eu/hexasis/baseline/central/stores/AccountDatabaseSchema.java` creates the current tables with `IF NOT EXISTS` but has no explicit schema-version/migration path. Introduce ordered, repeatable migrations and verify that an existing database can be backed up and restored across upgrades.