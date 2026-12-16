---
sessionId: session-261216-172845-1y2j
---

# Requirements

### Overview & Goals
Create a root-level `HYTALE.md` that maps Baseline’s Minecraft integration to a feasible Hytale server-plugin implementation roadmap. This task produces planning documentation only; it does not implement the Hytale plugin or refactor existing modules.

### Scope
- **First-release scope:** relay chat and server events; server status and online-player presence; player profile synchronization; authenticated relay connection; whitelist snapshots, login checks, revocation, and offline-cache behavior.
- **Hytale delivery model:** server-side plugin using Hytale’s supported server APIs; player-visible output uses native server/client capabilities. The official [Hytale Modding Strategy and Status](https://hytale.com/news/2025/11/2025-11-20-hytale-modding-strategy-and-status) says client mods are not intended and notes that some client behavior is not exposed.
- **Deferred:** custom client mods, chat UI and mention completion, image/screenshot uploads, media previews, and other client-only interactions. Record these as future feasibility work, not first-release acceptance criteria.
- **Out of scope for this task:** Java/Gradle implementation, changes to Central or the wire protocol, and changes to the existing Minecraft feature set.
- Add a discoverability link to `HYTALE.md` from the root `README.md`.

# Technical Design

### Current Implementation
- `core` contains Baseline protocol models and validation; `.docs/PROTOCOL.md` documents the current version-7 relay contract and authentication requirements.
- `client/src/main/java/eu/hexasis/baseline/client/connection/RelayConnection.java` owns WebSocket lifecycle, chat/event traffic, profiles, whitelist handling, and client-adjacent features including mentions, private messages, and image uploads. `client/.../config/Config.java` and `client/.../whitelist/Cache.java` provide shared configuration and cached access/profile state.
- `minecraft/shared/.../MinecraftServerRuntime.java` owns server lifecycle, status publication, login/profile checks, and whitelist enforcement through `MinecraftServerRuntimeHost`; Fabric’s `fabric/Entrypoint.java` and NeoForge’s `neoforge/Entrypoint.java` adapt loader events and game APIs.
- `settings.gradle` declares the Gradle modules. `.docs/SYNCHRONIZATION.md` distinguishes login checks, whitelist snapshots, and online profile subscriptions.

### Key Decisions
- Follow the selected shared-runtime architecture: define a new platform-neutral `server-runtime` Java library for server lifecycle, relay orchestration, profile/login decisions, and whitelist behavior. Keep game APIs, configuration persistence, thread scheduling, player messaging, and enforcement actions behind a documented host interface.
- Add a Hytale server-plugin adapter that depends on `server-runtime` and `core`; adapt `minecraft:shared` and its loader entrypoints to the same runtime while preserving existing Minecraft behavior.
- Keep client presentation/media responsibilities outside the Hytale server runtime. Refactor `RelayConnection` at an explicit transport/service boundary so existing Minecraft client behavior remains available and Gradle dependencies remain acyclic; avoid changing the Central protocol.
- Before committing to concrete Hytale hooks or JVM/toolchain settings, verify the target Hytale version’s plugin API for lifecycle, chat, identity, login admission, player removal, scheduling, persistence, and packaging. Treat unavailable hooks as a feasibility blocker or documented behavior change.

### Proposed Data Flow
Hytale and Minecraft adapters translate game events into the shared runtime; the runtime uses existing `core` contracts with Central and returns messages, profiles, and access decisions through each platform host.

```mermaid
graph LR
  HytaleAPI[Hytale server APIs] <--> HytalePlugin[Hytale plugin adapter]
  HytalePlugin <--> Runtime[Shared server runtime]
  MinecraftAPI[Minecraft loader APIs] <--> MinecraftAdapter[Minecraft adapters]
  MinecraftAdapter <--> Runtime
  Runtime <--> Core[Core protocol]
  Core <--> Central[Central relay]
```

### File Structure
- Add `HYTALE.md` at the repository root as the port roadmap and link it from `README.md`.
- The roadmap should call out the future `server-runtime` Gradle module and a Hytale plugin module, plus the required `settings.gradle` inclusion and dependency direction.
- The eventual modules should have their own README documentation linked from the root `README.md`, following the repository’s module-guide convention.

### Risks
- Hytale’s modding APIs are evolving and some client behaviors are intentionally not exposed; confirm each required server hook against the selected API before implementation.
- `RelayConnection` currently combines server-reusable relay logic with client-adjacent behavior. Extracting it without a dependency cycle or regressions requires compatibility coverage for both Minecraft loaders.
- Preserve the existing trust boundary: server credentials remain server-side, relay use is authenticated, and whitelist enforcement must not trust client-supplied identity or scope.

# Testing

### Validation Approach
- Check that `HYTALE.md` clearly separates first-release requirements from deferred client features and identifies server API feasibility as a gate.
- Verify Markdown links, Gradle module references, protocol/version statements, and Mermaid syntax against the repository and official Hytale strategy source.
- When the roadmap is implemented, preserve current `minecraft:shared` and `client` behavior with regression tests, then validate the Hytale plugin against a target-version server.

### Key Scenarios
- Relay authentication and reconnect/lifecycle behavior; server-start/stop events and periodic status/presence publication.
- Incoming/outgoing chat and supported server events, including execution on the correct game thread.
- Live login checks, cached fallback during relay outages, whitelist snapshot replacement, revocation, and player removal.
- Online profile updates, including behavior when Hytale lacks an equivalent nickname/color presentation hook.
- Existing Fabric and NeoForge regression suites continue to pass after runtime extraction.

### Test Changes
- Add focused unit tests around the extracted runtime and host contract, plus Hytale adapter tests for event-to-host translation and configuration/identity boundaries.
- Give each new test a unique `VCS-UT-HYT-###` TestID trait; follow the repository’s JUnit 5 convention, as shown by `MinecraftServerRuntimeTest`’s `@Tag("TestID=...")`.

# Delivery Steps

###   Step 1: Document Hytale scope and feature mapping
`HYTALE.md` states the selected server-essential scope and maps existing Baseline behavior to Hytale capabilities.
- Add the root document with the purpose and boundaries of this planning task.
- Map relay chat/events, player status/presence, profile sync, authentication, and whitelist flows to existing Baseline contracts.
- Mark client-only UI/media functions as deferred and cite Hytale’s official server-side-first policy.

###   Step 2: Specify shared-runtime architecture and feasibility gates
`HYTALE.md` defines the selected shared-runtime boundary and the Hytale API capabilities that must be verified before implementation.
- Describe `server-runtime`, the Hytale server-plugin adapter, and the migration of `minecraft:shared` to the shared contract.
- Document data flow, dependency direction, compatibility expectations for `client`/Minecraft, and the risk that `RelayConnection` mixes server and client-adjacent behavior.
- List Hytale lifecycle, chat, identity, login, scheduling, persistence, packaging, and JVM/version checks as an implementation gate.

###   Step 3: Add implementation roadmap and document links
`HYTALE.md` contains an ordered implementation and validation roadmap, and readers can reach it from the root README.
- Outline staged work for runtime extraction, Hytale plugin integration, regression coverage, and release documentation without implementing those changes now.
- Record protocol/security invariants and test scenarios, including the repository’s unique `VCS-UT-HYT-###` test-ID convention.
- Add a link to `HYTALE.md` in the root `README.md` and verify document links, module references, and the Mermaid diagram.