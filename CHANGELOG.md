# Changelog

## [1.0.2] - 2026-12-21

### Added

- Configurable container UID/GID and Web Admin host-publish address for bind-mounted storage and authenticated network access; loopback remains the default.

### Fixed

- Embedded the Kotlin standard library in the NeoForge JAR and aligned its version range with Kotlin 2.5+ to avoid conflicts with modpack dependencies.

## [1.0.0] - 2026-12-21

Initial release.

### Added

- Central relay service with SQLite-backed accounts, platform identity links, scoped/global roles and channels, Discord integration, and operator console.
- Embedded Svelte web panel with OIDC access control, audit history, server and account management, relay diagnostics, player statistics, and session geography.
- Fabric and NeoForge Minecraft integrations and a Hytale server plugin, with shared chat, profile, and whitelist synchronization.
- Docker Compose deployment and GitHub Actions release publishing for Central containers and versioned Central/game-server JARs.

### Reliability and data integrity

- Versioned, transactional SQLite upgrades with enforced global-role/channel cascades and monotonic player-session timestamps.
- Explicit 180-day retention for audit, session, and relay-volume history; deleting a server purges its session and relay history, with legacy synthetic-source collisions preserved safely.
- Automated module tests, web-panel behavior/accessibility checks, multi-loader builds, and release validation before publishing.