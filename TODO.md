# TODO

Open work is ordered by priority, then estimated effort. Each item describes an observable outcome for completion.

## P1 — Compatibility and chat notifications

- [ ] **[P1 · M] Verify vanilla-client joinability on modded servers.** Test vanilla clients joining both Fabric and NeoForge servers with Baseline installed. Fix only reproduced incompatibilities, and verify optional Baseline features fail gracefully when a joining player does not have the client mod.
- [x] **[P1 · M] Resolve submitted linked-account mentions server-side.** Convert matching `@name` tags to Discord user pings only for linked accounts and suppress raw unlinked mention syntax; vanilla players can type tags manually. Remove any client-side mention mechanics.

## P2 — Relay quality and chat features

- [x] **[P2 · M] Measure and optimize relay processing latency.** Instrument server-side message processing and enqueue/relay overhead separately from network transit. Report processing percentiles, optimize against measured bottlenecks toward sub-millisecond processing where practical, and verify changes do not lose or reorder messages; do not make an end-to-end latency guarantee.
- [x] **[P2 · M] Audit for reproducible bugs and add regression fixes.** Time-box a focused review of relay, protocol, Discord, admin, and Minecraft-loader behavior. The current review has found no confirmed defect; reproduce and document any finding before adding a specific fix, with a regression test for each confirmed bug.
- [x] **[P2 · L] Add cross-server `/tell` and `/whisper` commands.** Let players send private messages to players online on any Baseline-connected game server. Suggest recipients from the online players across connected servers, and deliver messages only while both players are online.
- [x] **[P2 · L] Support round-trip Discord emoji and stickers in Minecraft chat.** Support sending and displaying Discord emoji/sticker content between Minecraft and Discord using escaped inline markers within the existing text `CHAT` contract. Validate markers safely, preserve readable fallback for unsupported content, and cover both directions with regression tests.
- [x] **[P2 · L] Migrate the web panel to Svelte and Vite.** Build a Svelte single-page app with Vite and bundle its generated assets into the existing `web-admin` resources. Keep Java `AdminPanel` serving the UI and preserve existing same-origin JSON endpoints, event streams, and deployment behavior.

## P2 — Administration and operations

- [x] **[P2 · S] Add deployment health and readiness checks.** Expose a health signal for the central service and add a Docker `HEALTHCHECK` that distinguishes startup/readiness from process failure without exposing administrative operations.
- [x] **[P2 · M] Make administrative actions auditable.** Persist each action, target, timestamp, outcome, and available operator identity; define a retention policy and redact credentials and one-time tokens.
- [x] **[P2 · M] Add automated web-admin behavior tests.** Add browser or component coverage for key admin workflows and accessibility checks, while retaining Java tests for the embedded server and APIs.

## P2 — Player statistics

- [ ] **[P2 · M] Record player session history.** Store player UUID, server, start/end timestamps, and duration; reconcile sessions left open by shutdowns or missing disconnect events, avoid chat content, and define access and retention controls.
- [ ] **[P2 · M] Add player statistics pages to the current admin panel.** Provide operator-facing summaries and visualizations of collected player statistics, with date-range and server filters and aggregate data by default.
- [ ] **[P2 · S] Track live and peak concurrency.** Show players online now by server and network-wide, plus daily and weekly peaks, distinguishing player counts from connected game-server counts.
- [ ] **[P2 · M] Report active and returning players.** For selectable periods, count unique players, first-time players, and returning players without conflating them with registered Baseline or linked Discord accounts.
- [ ] **[P2 · S] Summarize play time.** Show total, average, and median session duration for clear date ranges, with an explicit rule for sessions still in progress.
- [ ] **[P2 · M] Visualize activity trends.** Chart joins and active players over time, optionally grouped by hour or day, without exposing individual behavior by default.
- [ ] **[P2 · M] Compare server engagement.** Report unique players, sessions, and play time per server; optionally track transitions between connected servers.
- [ ] **[P2 · S] Track chat and relay volume (optional).** Count messages by server or platform and relay failures without storing message bodies or private-message contents.