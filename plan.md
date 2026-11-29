# Plan: Baseline Account and Chat System

## Problem

Build a central Hexasis system that owns accounts, server registrations, roles, nicknames, and cross-platform chat synchronization. The concept has no implementation stack or protocol yet, and the current repository is only a Java `Main` placeholder.

## Confirmed product decisions

- Admins create Baseline accounts initially; Discord or Minecraft linking does not create accounts.
- Admins are authorized by an explicitly configured allowlist of Discord user IDs.
- Discord account links are made manually through a bot command and must target an existing Baseline account.
- Discord integration is a bot in a single guild.
- Minecraft integrations are mods for Fabric 26.3 and NeoForge 1.21.1.
- Chat consists of one global channel and one channel per registered Minecraft server.
- Each Minecraft server's chat has its own dedicated Discord channel, in addition to the global Discord channel.
- Discord role mappings target the single guild.
- Baseline roles are scoped per Minecraft server and identified as `server_id:role_id`; role mappings and whitelist behavior must respect that scope.
- The latest nickname and role assignment in Baseline is authoritative.
- If a platform rejects a role update, keep the requested role state in the Baseline database, record the failed synchronization, and notify a configured log channel when available. Do not roll back the Baseline role state.
- If a platform rejects a nickname update, retain the previously agreed rollback behavior unless changed separately.

## Proposed approach

Use a Gradle multi-project monorepo with a platform-independent `core`, the central service, and an Architectury Minecraft project:

- `core/` — platform-independent domain model, IDs, shared protocol/data contracts, and synchronization rules.
- `central/` — Javalin API, SQLite persistence, Discord bot, and Docker image; depends on `core`.
- `minecraft/common/` — shared Minecraft mod implementation using Architectury; depends on `core`.
- `minecraft/fabric/` — Fabric 26.3 entry point, metadata, and loader-specific code; depends on `minecraft/common` and `core`.
- `minecraft/neoforge/` — NeoForge 1.21.1 entry point, metadata, and loader-specific code; depends on `minecraft/common` and `core`.

Keep platform-specific code in its loader project, share Minecraft-facing logic through Architectury common, and keep transport/domain contracts in `core`. The central service uses REST for commands/configuration and WebSockets for live events. Represent chat as a global channel plus one channel per registered Minecraft server, each with a dedicated Discord destination. Because Fabric 26.3 and NeoForge 1.21.1 target different Minecraft versions, validate Architectury/toolchain support and shared-source compatibility before building the mod features; isolate version-specific code where APIs differ.

## 1. Decide the technical baseline

- Use a root Gradle multi-project build with `core`, `central`, and Architectury `minecraft/common`, `minecraft/fabric`, and `minecraft/neoforge` projects.
- Use Java, Javalin, and SQLite persisted on a Docker volume for the central service; use REST endpoints and WebSockets for live sync.
- Keep `core` free of Minecraft-loader, Discord, and service-framework dependencies. Put shared Minecraft API usage in Architectury common and loader-specific code in the Fabric/NeoForge projects.
- Package the service and Discord bot in one Docker image/container initially; inject secrets/configuration at runtime.
- Keep deployment single-instance initially; revisit PostgreSQL and multi-replica coordination if scale or availability requirements outgrow SQLite.
- Authenticate admin commands by checking the invoking Discord user ID against a configured allowlist; protect bot and server credentials.
- Verify Architectury plugin/API support, mappings, Java toolchains, and dependency compatibility for Fabric 26.3 and NeoForge 1.21.1 before implementation.

## 2. Establish the monorepo and shared core

- Add root `settings.gradle` and shared build configuration for `core`, `central`, and the Architectury common, Fabric, and NeoForge projects.
- Create the `core` module for platform-independent domain types, `server_id:role_id` identifiers, protocol messages, and versioned synchronization rules.
- Keep persistence and web/API concerns in `central`; keep Discord and Minecraft APIs out of `core`.
- Put shared mod behavior in Architectury common, with separate Fabric and NeoForge entry points, metadata, and compatibility shims where required.
- Confirm common-source compatibility across the target Minecraft versions early; move incompatible game-version-specific behavior into the respective loader/version project.
- Build and test projects independently as well as through the root build; produce a separate distributable mod artifact for each loader.

## 3. Model the core domain

- Add entities for `BaselineAccount`, linked Discord/Minecraft identities, nickname, role, registered server, server role, and chat channel.
- Define stable IDs and timestamps for every mutable entity.
- Decide ownership and uniqueness rules:
  - Accounts are created by admins; linking an external identity requires an existing account.
  - An external Discord or Minecraft identity can link to only one Baseline account.
  - Role IDs are namespaced by server as `server_id:role_id`; role membership and mapping operations cannot cross server boundaries.
  - Nickname and role writes have a monotonically ordered version; the newest Baseline write is authoritative.
  - Server registration tokens are unique and not reusable.
  - Discord role mappings target the single configured guild; Baseline roles and membership are scoped to their Minecraft server.
- Model exactly one global chat channel and one chat channel for each registered Minecraft server.
- Define domain operations for linking identities, updating nicknames, assigning roles, registering servers, and reconnecting integrations.
- Ensure stale synchronization events cannot overwrite a newer nickname or role assignment. Keep Baseline role state when a platform rejects it, persist sync status for retry and inspection, and retain prior nickname values for the agreed nickname rollback behavior.

## 4. Build the central persistence and API

- Implement the `central` module entry point and dependency wiring.
- Add a database migration tool and initial schema.
- Implement CRUD and command endpoints for:
  - Admin-created accounts and external identity links
  - Nickname resolution
  - Baseline roles
  - Server registration and server roles
  - The global chat channel and each server's chat channel
- Require authentication for all mutating operations.
- Use scoped service credentials for registered Minecraft servers.
- Make role writes durable in Baseline even if a platform rejects synchronization; persist per-platform sync outcomes, retry state, and an audit event. Send failures to a configured log channel when available.
- Keep nickname rejection handling separate and use the previously agreed rollback behavior for nicknames.
- Add structured errors, request logging, health checks, and configuration validation.

## 5. Create server registration and synchronization

- Implement server enrollment with a short-lived setup code or admin-issued credential.
- Exchange enrollment credentials for a unique server identifier and scoped access token.
- Support server heartbeat and status reporting.
- Version the sync protocol and include retry-safe event IDs.
- Persist synchronization state so reconnecting services can recover missed events.
- For per-server role-based Minecraft whitelists, add explicit grant/revoke reconciliation and expiry behavior, applying the latest accepted role state.

## 6. Implement Discord integration

- Run a Discord bot for the single configured guild; keep bot authentication separate from linked-user identity verification.
- Map per-server Baseline roles to configured Discord roles in that guild, accounting for Discord roles being guild-wide. Failed role application must not erase the Baseline role assignment.
- Sync account nickname changes to the mapped Discord nickname.
- Add outbound and inbound delivery for the global Discord channel and each server's dedicated Discord channel.
- Inbound events should resolve the sender to an already-linked Baseline account; they must not create accounts.
- Provide an admin-only bot command to create accounts and a manual link command for linking an existing account to a Discord identity; check the invoking admin ID and audit both operations.
- Handle missing permissions, deleted guild objects, and Discord rate limits explicitly.

## 7. Implement Minecraft integration

- Implement shared mod functionality in Architectury common against the shared `core` protocol, then connect it to the Fabric 26.3 and NeoForge 1.21.1 platform projects.
- Register chat and whitelist capabilities during enrollment.
- Sync global-channel messages to connected Minecraft servers and dedicated server-channel messages only to their originating server; relay each server channel through its corresponding Discord channel.
- Sync account nicknames and server-scoped role-derived whitelist membership to each server.
- Reconcile state periodically rather than depending only on real-time events.
- Document a safe behavior when a server is offline or the central service is unavailable.

## 8. Deliver chat synchronization

- Define a normalized message with sender identity, source, channel, text, and timestamp.
- Prevent message loops and duplicate delivery by tracking source-event IDs.
- Add moderation hooks before cross-platform fan-out.
- Keep source-platform formatting isolated from the central data model.
- Route the global channel between its Discord channel and all participating Minecraft servers; route each server channel between that server and its own dedicated Discord channel.

## 9. Test and verify

- Add unit tests for domain rules and identity/role conflict handling.
- Add central integration tests for database operations and API authorization.
- Add contract tests for Discord and both Architectury platform projects using local fake implementations.
- Verify root Gradle builds, Architectury common, and both loader-specific builds.
- Test offline server reconnect, duplicate/stale events, permission changes, newest-write-wins propagation, and ensure rejected role updates remain in Baseline with a recorded failure and log-channel notification where configured. Test nickname rejection rollback separately.
- Add end-to-end scenarios for admin account creation, linking, nickname sync, whitelist sync, global chat, and per-server chat.

## 10. Rollout

- Complete one vertical slice first: admin-created account, server registration, global chat, and one-directional message delivery.
- Add the Discord bot and Architectury-based Minecraft mod, verifying separate Fabric and NeoForge artifacts and shared behavior where compatible.
- Produce setup documentation for central configuration and registered server onboarding.
- Before enabling production synchronization, add audit logs for role, nickname, whitelist, and channel mapping changes.

## Remaining decisions

- Confirm whether the initial single-container SQLite deployment is sufficient, or whether multiple service instances/high availability are required from the start.
- Define how a Discord role can represent a server-scoped Baseline role without unintentionally granting that role across Minecraft servers, given Discord roles are guild-wide.
- Decide which Discord channel receives sync-failure logs and whether notification is required or optional when no log channel is configured.
