## [1.0.4] - 2026-12-22

### Added

- Report server start timestamps and calculate uptime centrally; alert administrators when a server stops sending status packets for one minute.
- Display Baseline Discord bot uptime through its activity status.

### Changed

- Group consecutive relay messages by type and source, and show scope IDs and configured role colors in the web panel.

### Fixed

- Use the source server's registered profile picture for event webhook avatars while retaining player icons for chat messages.
- Prevent Central-only Docker builds from resolving unrelated Fabric dependencies, avoiding Maven Central rate limits.