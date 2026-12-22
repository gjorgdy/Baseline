# C++ and C# Game-server Integration Development

This guide covers building a Baseline integration for a game server implemented in C++ or C#. Unlike the Java/Gradle adapters in this repository, a native or .NET plugin cannot directly depend on `:common:protocol`, `:common:networking`, or `:common:gameserver`. Implement the integration in the target game's supported language and use the documented Baseline WebSocket protocol as the interoperability boundary; do not introduce a JVM bridge just to reuse those modules.

For a Java adapter that can use the shared runtime, see [DEVELOPMENT.md](COMPAT-DEVELOPMENT-JAVA.md). For exact wire fields and message behavior, treat the [protocol reference](.docs/PROTOCOL.md) as authoritative.

## Architecture

Keep the game API and relay client behind a small adapter boundary. The protocol client owns WebSocket connection, authentication, JSON serialization, and relay state; the game adapter translates between relay events and native game operations.

```mermaid
graph LR
  Game[Game server API] <--> Adapter[C++ or C# adapter]
  Adapter <--> Relay[Language-native relay client]
  Relay <--> Protocol[Baseline WebSocket protocol]
  Protocol <--> Central[Central relay]
```

Keep the code in separable responsibilities, even if the target game packages them into one plugin:

- **Game adapter:** plugin entrypoint, configuration, lifecycle hooks, player identity mapping, chat/event translation, and scheduling native game work.
- **Relay client:** authenticated WebSocket lifecycle, protocol-version checks, message parsing/validation, reconnect behavior, and request correlation.
- **Platform policy:** account identity and access decisions supported by Central; do not silently substitute another game's identity namespace.

The protocol is UTF-8 JSON text over WebSocket. Each text message is one JSON object with the documented `version`, `type`, and `data` envelope; it is not newline-delimited. The current protocol is version 9, and Central rejects other versions. `HELLO.platform` currently accepts only `minecraft` and `hytale`, so a new game requires coordinated protocol and Central changes before its integration can authenticate as that platform.

## Language-specific starting points

Use libraries already supported by the game server or engine where possible; these are examples, not required dependencies:

- **C++:** use the engine's WebSocket API or a maintained WebSocket implementation such as Boost.Beast, and the engine's JSON support or a library such as `nlohmann/json`. Keep ownership and shutdown of the I/O context/thread explicit, and expose parsed relay events to the game through a thread-safe queue or the server's scheduler.
- **C#:** use `ClientWebSocket` for transport and `System.Text.Json` for JSON, unless the game server provides a supported equivalent. Use cancellation tokens for connection and receive loops, dispose sockets on stop/reconnect, and dispatch game operations through the server's main-thread scheduler.

In both languages, preserve optional and nullable fields as specified instead of assuming every message has every property. Treat UUIDs as canonical strings on the wire, validate incoming frames before applying them, and keep protocol DTOs separate from game API objects.

## Implementation workflow

### 1. Confirm the target API and supported scope

Choose the game/server versions, plugin mechanism, and supported distributions. Verify the target API provides the hooks your release needs:

- Plugin discovery, initialization, startup, shutdown, and configuration persistence.
- Chat interception and native server-side delivery of relayed messages and events.
- Stable player identifiers and names, player enumeration, online/max-player status, and disconnect operations.
- Login admission checks, preferably asynchronous, and a way to schedule game-state changes on the correct thread.
- A supported way to package and deploy the plugin or extension.

Identify unavailable hooks early. Client-only interfaces, mention completion, image uploads, and media previews need capabilities beyond a server-only adapter; defer them unless the target game provides supported client APIs.

### 2. Establish the language-native project

Create a build in the format expected by the target game (for example, CMake for C++ or the game's supported .NET project layout for C#). Keep Baseline protocol and relay code in a reusable library where practical, and keep game-specific code in the adapter/plugin project. Pin compatible dependency versions, automate the build and unit tests, and do not vendor game-server SDKs unless their license and distribution terms permit it.

Keep the project independent of the repository's Gradle graph. The existing Java module paths are useful architectural references, but they are not C++ or .NET packages. Document supported game/API versions, build/test commands, installation, configuration, and external server files in the new integration's own guide. If it is maintained in this repository, link that guide from the root README. Never commit server binaries, assets, credentials, or local player data.

### 3. Implement protocol and connection behavior

Implement the protocol from [.docs/PROTOCOL.md](.docs/PROTOCOL.md), not from assumptions based on the Java classes. At minimum:

1. Connect to the configured WebSocket endpoint and send the documented `HELLO` frame with the protocol version in the envelope and the server name, platform identifier, and server token in `data`.
2. Verify the registration response before treating the connection as ready; handle rejection and incompatible protocol versions visibly.
3. Parse each text frame as one complete JSON object, validate its envelope and required fields, and route each supported message type to a typed handler.
4. Serialize outgoing chat, event, status, presence, player-subscription, and login-check messages using the exact documented field names and types.
5. Handle disconnect, timeout, cancellation, and reconnect without leaking threads/tasks or duplicating subscriptions. On reconnection, follow the protocol's registration and initial synchronization flow again.

Use `wss://` for public or untrusted networks. Treat the server token as a secret: load it from server-side configuration or a secret store, never expose it to players, logs, client binaries, or source control. Do not trust a client-supplied server ID or player identity when constructing authenticated relay messages.

### 4. Bridge relay events to game lifecycle safely

Keep socket receive/send work off the game thread. Convert incoming frames to immutable events, then schedule any operation that reads or mutates game state through the target server's documented scheduler. Apply the same rule to outgoing events if the game API requires them to originate on its thread.

Wire plugin lifecycle once per server instance: start configuration and relay services at the appropriate startup phase, publish current status and online players after the server is ready, update presence on player join/leave, and cancel timers/tasks and close the socket at shutdown. Do not block a game tick waiting for the relay. Bound pending work and log protocol errors without logging credentials or sensitive player data.

### 5. Add identity, profile, and whitelist support deliberately

Use the game's stable, server-verified player ID as its identity; usernames are display data and can change. If the integration supports login checks, profiles, or whitelist enforcement, Central must recognize that platform and provide the corresponding account-linking and authorization behavior.

The current platform set is defined by `BaselinePlatform` and validated by Central. Before enabling a new platform, update the protocol platform values and validation, authenticated server registration/token binding, persistence and account linking, login/profile and whitelist decisions, plus relevant Discord and web-admin flows. Update the protocol reference and integration guides at the same time. A new platform identifier should represent the game, not whether its plugin is written in C++ or C#.

Treat Central as the authority for live access decisions. If implementing offline behavior, specify and test how cached decisions are persisted, expired/replaced by complete snapshots, and reconciled with revocations; fail closed when enforcement is enabled and access cannot be verified. Do not claim parity with `:common:gameserver` until the corresponding behavior is implemented and tested.

### 6. Test interoperability and failure paths

Use protocol examples and validation rules in [.docs/PROTOCOL.md](.docs/PROTOCOL.md) as test vectors. Keep tests runnable without a live game server where possible, and cover:

- Serialization/deserialization of every message type the adapter uses, including optional and unknown fields.
- Successful registration, rejected credentials, version mismatch, malformed frames, disconnect, reconnect, and clean shutdown.
- Chat/event routing and status/presence updates, including game-thread dispatch.
- Login allow/deny decisions, identity mapping, whitelist snapshot replacement, revocation, and relay outage behavior if those features are supported.
- Unsupported capabilities being reported or safely ignored rather than advertised as working.

Assign each test a unique `VCS-UT-<AREA>-NNN` ID, using the test framework's supported metadata or naming convention. Existing Java tests use JUnit tags such as `@Tag("TestID=VCS-UT-<AREA>-001")`.

Use a local Central instance and a disposable target server for smoke tests. Register a dedicated test server and use a test-only token; verify relay connection, chat in both directions, player presence, supported access behavior, restart/shutdown, and behavior while Central is unavailable. Keep server files and test credentials outside source control. The [Central setup guide](.docs/modules/central/README.md#docker-compose) describes the local Central workflow.

Before release, verify the plugin against each supported game/API version, document its real feature support and limitations, and confirm the packaged artifact contains the required client dependencies without bundling or distributing proprietary server APIs.