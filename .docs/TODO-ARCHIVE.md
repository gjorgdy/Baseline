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

## Additional completed items moved from TODO.md on 2026-12-13

### P1 — Image handling

- [x] **[P1 · M] Fix client image pasting with Ctrl+V.** Verified image clipboard handling and added text-only clipboard regression coverage so ordinary chat text remains available to vanilla paste behavior.
- [x] **[P1 · M] Relay Minecraft-shared images through the Discord media proxy.** Wait for Discord's upload response, validate its media-proxy URL, and relay no chat notice on failed or unusable uploads.

### P2 — Chat presentation

- [x] **[P2 · L] Add colored user nametags compatibly.** Reused the existing nickname and role-color profile sync and activated player-name styling on both loaders without changing the protocol; vanilla-client runtime joins remain unverified in `modules/minecraft/COMPATIBILITY.md`.
- [x] **[P2 · S] Match vanilla advancement message text color in recaps.** Applied gray styling to the full advancement recap sentence, matching the vanilla event-message treatment.
- [x] **[P2 · S] Make advancement names in recaps hoverable.** Added a hover tooltip containing the advancement description.
- [x] **[P2 · S] Make player names in event messages hoverable.** Added identity tooltips to names in join, leave, death, and advancement messages.
- [x] **[P2 · S] Distinguish event messages with a darker background.** Darkened colored-pipe event rows only, including wrapped rows, in both client loaders.

### P3 — Project maintenance

- [x] **[P3 · L] Remove dangling code across modules.** Removed the unused advancement recap chat-color mapping and retained code still referenced by supported paths.
- [x] **[P3 · L] Audit modules against `AGENTS.md`.** Confirmed all module README coverage and root links, reviewed cross-module interface Javadocs, and added the required test traits to new unit tests.
- [x] **[P3 · M] Review all project documentation.** Corrected image-upload behavior and compatibility-test statements and linked each Minecraft adapter guide from the architecture references.

## Completed items moved from TODO.md on 2026-12-19

### Web admin: Statistics

- [x] Turn the “Joins and active players” panel in player stats into a graph.
- [x] Allow users to select a date range with explicit start and end dates, in addition to preset time spans.
- [x] When stats are filtered by a player, hide general statistics such as “Chat and relay volume” and “Unique players.”
- [x] When stats are filtered by a player, replace “Live players” with “Active Player State,” showing the player’s active server and how long their session has been ongoing.
- [x] Replace the current world map with a proper world map; evaluate OpenStreetMap as a source.
- [x] Add more useful and interesting statistics to the Overview page.

### Web admin: Servers and interaction

- [x] Include each server’s `<server>-image-share` traffic in the server’s main chat and relay volume.
- [x] Show online users’ Baseline nicknames on the Servers tab.
- [x] Prevent background page-data refreshes from resetting fields the user is editing.
- [x] Automatically collapse consecutive similar messages on the Relay Traffic tab.
- [x] Remove “Settings loaded.” from the Settings tab and explain that it was success feedback confirming the settings fetch had completed.
- [x] Remove “Saved token” from the Settings tab and explain that the control was for keeping or removing the stored Discord bot token; preserve a clear way to remove the token if needed.

### Minecraft clients

- [x] Fix inline rendering of Discord emojis on Minecraft clients by rendering the actual Discord emoji images rather than converting them to Unicode.
- [x] Fix `CTRL+V` image sharing on Minecraft clients.
- [x] Add all known GIF providers, including Tenor and Giphy, to the client URL handler.
- [x] Make clicking anywhere on an OpenGraph link preview open its URL.

### Documentation

- [x] Create `SUGGESTIONS.md` with at least 25 ideas (no more than three sentences each) for improving the central server, mods, or development practices.

### Central server and operations

- [x] Support graceful shutdown that drains active connections and flushes queued database writes. Deployments could restart without abruptly dropping messages or losing pending persistence work.

### Discord and relay

- [x] Show delivery status and retry history for Discord webhook actions in the admin panel. An administrator could quickly tell whether a missing message is pending, retried, or permanently rejected.
- [x] Add relay traffic filters for event type, server, player, and time range. Investigating one player's recent activity would not require scanning unrelated traffic.
- [x] Make webhook and bot permission problems visible with actionable diagnostics in the admin panel. Clear guidance such as a missing channel permission would reduce trial-and-error troubleshooting.

### Development and maintainability

- [x] Add a CI workflow that runs focused tests for every module and a full multi-loader build on pull requests. Contributors would get early, repeatable feedback when a change breaks one platform but not another.
- [x] Add static analysis checks for dependency vulnerabilities, formatting, and common Java mistakes. Automated checks could catch preventable quality and security issues before code review.
- [x] Add performance benchmarks for chat rendering, image decoding, and high-volume relay message handling. Baseline measurements would reveal regressions that functional tests do not detect.
- [x] Remove the `:central:bootstrap` -> `:common:gameserver` dependency.

## Completed items moved from TODO.md on 2026-12-21 (v0.1.0)

### Web panel

- [x] Refactor the web panel to use a consistent, reusable styling approach. Kept shared CSS custom properties and theme-specific styles; Tailwind was not practical because it would add a parallel styling system.
- [x] Refactor repeated account-link rows into reusable Svelte components and centralize request-failure notifications.
- [x] Make the Links page filter panel fill the available width.
- [x] Show friendly network errors as notifications.
- [x] Add page crossfades with reduced-motion support and accessible inactive-page handling.

### Database integrity and retention

- [x] Enforce global role and channel referential integrity with surrogate keys and cascading foreign keys, including assignments, hierarchy links, and Discord mappings; preserve global scope when the central server ID changes.
- [x] Remove the redundant `user_links_by_user` index and verify lookups use `user_links_by_user_platform` after migration.
- [x] Define server deletion and statistics retention: remove the deleted server's sessions and relay metrics, reserve the synthetic `-image-share` suffix, and preserve ambiguous aggregates owned by a legacy server using that suffix.
- [x] Add ordered, transactional SQLite migrations tracked by `PRAGMA user_version`, including identity/server platform upgrades and legacy row repair.
- [x] Enforce monotonic player-session timestamps and normalize older data and out-of-order observations.

### Release

- [x] Add a validated shared SemVer version in `gradle.properties` and propagate it to all modules.
- [x] Automatically create versioned GitHub Releases when the version changes on `master`.
- [x] Build and publish versioned and `latest` Central images to GitHub Container Registry.
- [x] Build Central, Fabric, NeoForge, and Hytale JAR release assets and use `CHANGELOG.md` for release notes.

## Completed items moved from TODO.md on 2026-12-22

### Server status and uptime

- [x] Change server uptime reporting to send the server start timestamp and calculate elapsed uptime on Central.
- [x] Notify all admin users when a server goes offline after sending no status packets for one minute, without requiring a server-closed packet.

### Discord and relay

- [x] Investigate why Discord webhook event avatars still do not use the registered server profile picture correctly. Event webhook avatars use the source server's registered profile picture; chat messages retain platform player avatars.
- [x] Group consecutive relay traffic messages in the webpanel when they have the same type and source.

### Web admin and OAuth

- [x] Show only the scope ID, not the `<scope name> (<scope id>)` format, in role dropdowns.
- [x] Display roles in their configured color on the users page and in the role tree, using light gray when no color is set.
- [x] Advise on a player-facing website where players can sign in to their linked account using OAuth.
