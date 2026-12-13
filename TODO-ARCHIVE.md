# Completed TODO Archive

Completed items moved from `TODO.md` on 2026-12-12.

## P1 — Compatibility and chat notifications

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

- [x] **[P2 · M] Record player session history.** Store player UUID, server, start/end timestamps, and duration; reconcile sessions left open by shutdowns or missing disconnect events, avoid chat content, and define access and retention controls.
- [x] **[P2 · M] Add player statistics pages to the current admin panel.** Provide operator-facing summaries and visualizations of collected player statistics, with date-range and server filters and aggregate data by default.
- [x] **[P2 · S] Track live and peak concurrency.** Show players online now by server and network-wide, plus daily and weekly peaks, distinguishing player counts from connected game-server counts.
- [x] **[P2 · M] Report active and returning players.** For selectable periods, count unique players, first-time players, and returning players without conflating them with registered Baseline or linked Discord accounts.
- [x] **[P2 · S] Summarize play time.** Show total, average, and median session duration for clear date ranges, with an explicit rule for sessions still in progress.
- [x] **[P2 · M] Visualize activity trends.** Chart joins and active players over time, optionally grouped by hour or day, without exposing individual behavior by default.
- [x] **[P2 · M] Compare server engagement.** Report unique players, sessions, and play time per server; optionally track transitions between connected servers.
- [x] **[P2 · S] Track chat and relay volume (optional).** Count messages by server or platform and relay failures without storing message bodies or private-message contents.

## Completed items moved from TODO.md on 2026-12-13

### P1 — Compatibility and chat notifications

- [x] **[P1 · M] Verify vanilla-client joinability on modded servers.** Test vanilla clients joining both Fabric and NeoForge servers with Baseline installed. Fix only reproduced incompatibilities, and verify optional Baseline features fail gracefully when a joining player does not have the client mod.

### P2 — Protocol maintainability

- [x] **[P2 · M] Split protocol codecs without changing the wire format.** Refactor the shared envelope and message codecs in `BaselineProtocol` into focused components while preserving existing frame formats and behavior.
- [x] **[P2 · M] Consolidate snapshot chunk handling.** Share chunk validation and assembly between `SYNC` and `WHITELIST_SYNC`, preserving their distinct payload meanings; consider a unified typed snapshot frame only as a separately versioned protocol change.
- [x] **[P2 · M] Reuse genuinely shared profile shapes.** Use a documented shared profile representation and validation for overlapping fields across protocol messages, while keeping login decisions and whitelist-specific data distinct.
- [x] **[P2 · S] Share image metadata validation and size limits.** Keep Minecraft custom-payload chunks and `BIMG` WebSocket uploads binary and explicit while removing duplicated validation rules.
- [x] **[P2 · S] Preserve distinct request/result and snapshot/delta semantics.** Document and test why related message directions and state transitions remain separate during protocol cleanup.

### P3 — Versioned protocol cleanup

- [x] **[P3 · L] Remove obsolete compatibility-only protocol fields in a major version.** Confirm supported clients no longer need `SYNC.mention_users` or legacy camelCase `STATUS` spellings, then remove them with a protocol version bump and updated documentation and tests.
- [x] **[P3 · S] Evaluate the informational protocol timestamp.** Confirm whether supported consumers rely on it for diagnostics; remove it in a planned major version if unused, or document the reason for retaining it.