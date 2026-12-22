## [1.0.5] - 2026-12-22

### Added

- Show scoped game server player and availability status in mapped Discord channel topics.
- Add Minecraft chat shortcode suggestions and artwork for Unicode and Discord guild emojis, with click-to-insert support.

### Changed

- Send Minecraft status heartbeats independently of server ticks; newer status frames omit `uptime_seconds` while Central retains legacy support.
- Include target loader and game versions in the exported Minecraft and Hytale JAR filenames.

### Fixed

- Include required emoji dependencies in the Hytale runtime and client libraries in the NeoForge development runtime.
- Reconcile delayed Discord topic edits and report missing channel-topic permissions.
- Preserve relay protocol and WebSocket error details in diagnostics.
- Prevent invalid NeoForge emoji-click mixins and render media previews above the blurred background.
- Avoid resolving unrelated Fabric dependencies during Central-only Docker packaging.