---
sessionId: session-261213-170402-1wpd
---

# Requirements

### Overview & Goals
Authenticate the Baseline admin panel with Pocket ID using OIDC, while leaving Minecraft/game-client authentication unchanged.

### Functional Requirements
- Provide a Pocket ID sign-in and sign-out flow. Accept a login only after OIDC response validation and confirmation that the stable OIDC `sub` is in the configured admin allowlist.
- Require an authenticated, authorized session for dashboard assets, every `/api/*` endpoint, and `/api/events` (SSE). Keep OIDC callback/login/logout routes available as required by the flow, and leave `/health/live` and `/health/ready` public for monitoring and Docker health checks.
- Record the authenticated subject as the operator identity for successful and failed administrative actions; retain existing source-address audit data.
- Fail closed when required OIDC settings are missing or invalid; never silently serve the admin panel without authentication.
- Keep the existing game-server WebSocket registration and server-token authentication behavior unchanged.

### Scope
- In scope: `web-admin` OIDC/session handling and route protection; `central` configuration/wiring and audit attribution; panel sign-out affordance; operator setup and security documentation.
- Out of scope: changing the game-client authentication protocol, replacing Pocket ID, adding role-based authorization beyond the explicit subject allowlist, or making the panel publicly network-bound by default.

# Technical Design

### Current Implementation
`web-admin/src/main/java/eu/hexasis/baseline/admin/AdminPanel.java` hosts the panel and its JSON/SSE endpoints on JDK `HttpServer`; one request handler dispatches static assets, `/api/*`, and `/api/events`. `central/src/main/java/eu/hexasis/baseline/central/BaselineServer.java` constructs it on `127.0.0.1`, while `Main.java` configures the admin port. `CentralAdminPanelService.perform(...)` currently writes `unauthenticated` as the operator identity. Separately, `RelayClientConnection.register()` authenticates game servers through `AccountService.authenticateServer(...)`. The Docker health check uses the public readiness endpoint.

### Key Decisions
- Implement OIDC in the admin server rather than trusting proxy identity headers. This makes Baseline enforce the allowlist, session boundary, and audit identity itself; any TLS reverse proxy remains transport-only.
- Use a maintained Java OIDC client and Pocket ID discovery with the authorization-code flow (and PKCE/state/nonce validation provided by the library), not custom token-signature or protocol code. Pocket ID’s OIDC reference documents the supported flow: [OIDC reference](https://pocket-id.org/docs/reference/oidc).
- Keep the panel loopback-bound by default. Configure its externally visible redirect URI explicitly when accessed through a TLS-terminating proxy or tunnel; do not broaden network exposure as a side effect of adding login.
- Use a server-side session with a high-entropy opaque cookie (`HttpOnly`, `SameSite`, and `Secure` under HTTPS); expire/clear it on logout and reject state-changing requests without CSRF protection.
- Treat missing/invalid Pocket ID configuration as a startup error so the previous unauthenticated behavior cannot be restored accidentally.

### Architecture Diagram
```mermaid
graph LR
Browser --> AdminPanel
AdminPanel --> OIDCSession
OIDCSession <--> PocketID
AdminPanel --> CentralAdminPanelService
CentralAdminPanelService --> AccountService
```

### File Structure
- Update `web-admin/src/main/java/eu/hexasis/baseline/admin/AdminPanel.java` to handle login/callback/logout and apply authorization before serving protected routes.
- Add separate classes in `web-admin/src/main/java/eu/hexasis/baseline/admin/` for OIDC authentication, session storage, and the authenticated admin principal; keep each class in its own file.
- Update `web-admin/src/main/java/eu/hexasis/baseline/admin/AdminPanelService.java` with a documented way to pass the verified operator identity into actions.
- Update `central/src/main/java/eu/hexasis/baseline/central/Main.java` and `BaselineServer.java` to load and wire dedicated admin OIDC configuration; update `CentralAdminPanelService.java` to audit the verified identity.
- Update the admin frontend source under `web-admin/frontend/src/` with a sign-out control, and document OIDC setup in `central/README.md` and `example.env`.

# Testing

### Validation Approach
- Add focused unit/integration coverage in `web-admin/src/test/java/eu/hexasis/baseline/admin/AdminPanelTest.java` and `central/src/test/java/eu/hexasis/baseline/central/CentralAdminPanelServiceTest.java`; tag each new unit test with a `VCS-UT-` TestID following the repository’s existing JUnit tag convention.
- Use a test OIDC provider/client or controlled test doubles so tests do not require a live Pocket ID instance.

### Key Scenarios
- Valid OIDC response for an allowlisted subject creates a session; missing, expired, malformed, or invalid-state responses do not.
- Authenticated sessions access the dashboard, APIs, and SSE; anonymous and non-allowlisted users cannot.
- Health endpoints remain usable without a session, logout invalidates the session, and action audit entries contain the verified subject for both outcomes.
- Existing WebSocket server-token authentication tests continue to pass unchanged.

### Edge Cases
- Reject absent/invalid OIDC configuration, untrusted issuer/audience, expired sessions, and forged or missing session cookies.
- Verify `/api/events` is guarded before a stream is allocated, and that unauthorized API requests do not execute actions.

# Delivery Steps

###   Step 1: Add Pocket ID OIDC configuration and session flow
The admin server can complete a validated Pocket ID login and create or clear a server-side session.
- Add dedicated OIDC configuration parsing and startup validation in `central/src/main/java/eu/hexasis/baseline/central/Main.java`, following the repository’s environment-configuration conventions.
- Add separate OIDC client/authenticator and session-store classes under `web-admin/src/main/java/eu/hexasis/baseline/admin/`; use discovery and authorization-code flow with validated state, nonce, issuer, audience, and redirect URI.
- Wire the configured auth service through `central/src/main/java/eu/hexasis/baseline/central/BaselineServer.java` into `AdminPanel`.
- Require the configured subject allowlist and fail startup rather than allowing an unauthenticated fallback.
- Add tests for configuration validation, successful callback/session creation, rejected OIDC responses, and logout; tag each new unit test with a `VCS-UT-` TestID.

###   Step 2: Protect admin routes and attribute audited actions
Only allowlisted sessions can use admin content or operations, and each action is audited under its verified Pocket ID identity.
- Add route authorization in `web-admin/src/main/java/eu/hexasis/baseline/admin/AdminPanel.java` for dashboard assets, all `/api/*` routes, and `/api/events`; exempt only login/callback/logout and the live/ready health endpoints.
- Add CSRF checks for state-changing requests and ensure unauthorized SSE requests are rejected before stream resources are acquired.
- Extend the documented `AdminPanelService` action contract to carry the authenticated principal, then replace the hard-coded `unauthenticated` identity in `central/src/main/java/eu/hexasis/baseline/central/CentralAdminPanelService.java` while retaining source-address audit information.
- Add a sign-out control in `web-admin/frontend/src/` and test authorization, health endpoint availability, logout, action attribution, and existing WebSocket authentication regression behavior.

###   Step 3: Document secure Pocket ID deployment and configuration
Operators can register the OIDC client, configure an allowlist, and deploy the panel without exposing it directly.
- Update `central/README.md` with Pocket ID client registration, discovery/issuer, redirect URI, secret handling, stable-subject allowlist configuration, session behavior, and TLS proxy/tunnel guidance.
- Update `example.env` with non-secret OIDC configuration keys and clear placeholders; do not include client-secret values.
- Preserve the loopback binding and existing Docker health-check behavior in the documented deployment path.
- Run the `web-admin` and `central` test tasks and verify the client-auth regression coverage as part of the corresponding feature validation.