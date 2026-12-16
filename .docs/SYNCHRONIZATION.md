# Synchronization

This document describes the synchronization paths in Baseline: which state is shared, what triggers updates, and how the integrations recover from missed or stale updates. The wire-frame formats are documented in [PROTOCOL.md](PROTOCOL.md).

## Model and sources of truth

Central's SQLite database is authoritative for Baseline accounts, platform-scoped identities, nicknames, role definitions and assignments, server and channel definitions, and Discord mappings. Discord is an external system that is reconciled against mapped Baseline state for member nicknames and roles; selected Discord role metadata and member changes are also imported into Baseline. Minecraft clients and the Hytale server plugin receive snapshots or updates derived from Central's database and keep local whitelist caches for relay outages.

Most change notifications are in-process callbacks, not a durable event log. A mutation writes the database first and then notifies the relevant listeners. Discord REST operations and relay sends happen asynchronously or over live connections, so startup/periodic reconciliation and reconnect snapshots are important recovery paths.

## Trigger and synchronization matrix

| Trigger or notification | State synchronized | Destination and maintenance |
| --- | --- | --- |
| Account identity, nickname, or account changes in `AccountService` | Discord member nickname and mapped Discord roles when the account and Discord link still exist; online Minecraft/Hytale users' nickname, role color, and Baseline roles | The account-change callback schedules reconciliation of an existing linked Discord member and refreshes subscribed online-user profiles by platform and UUID. |
| Role assignment, role hierarchy, role-definition, or Discord role-mapping changes | Whitelist membership and player profile snapshots; online-user role/color profile; mapped Discord member roles when a mapping is linked | The role-assignment callback refreshes authenticated relay clients using the affected role scope. Global or broad profile changes notify all clients. Linking a role mapping also synchronizes accounts for the newly mapped Discord role. |
| Discord member role add/remove | Corresponding mapped Baseline role assignment | `AccountSynchronizer` grants or revokes the mapped Baseline role. These database mutations then use the normal Central callbacks to update other destinations. |
| Discord member nickname or effective-name change | Baseline account nickname | `NicknameListener` imports member nickname/name changes. The resulting account callback propagates the accepted nickname to other destinations, including back to Discord when needed. |
| Discord role name or color change | Mapped Baseline role display name and color | Role update events update mapped definitions immediately; the five-minute reconciliation also re-reads mapped role definitions. |
| Discord identity unlink | Mapped Discord roles on the unlinked member | A dedicated unlink callback removes all currently mapped roles from that Discord member. Baseline role assignments are retained; unlinking the identity does not revoke them. |
| Server registration, rename, deletion, or authenticated server metadata update | Discord status voice channels and their status-channel mappings | A server-change callback schedules a full status-channel reconciliation when a status category is configured. |
| Server connect, disconnect, lifecycle event, or `STATUS` frame | Discord status channel name and voice status | Connect and `server_started` set the channel to connecting; the first `STATUS` frame updates it to online with uptime/player counts. Disconnect and `server_closed` set it offline. |
| Minecraft or Hytale server connect or explicit whitelist request | Platform-scoped whitelist snapshot (player UUID, nickname, color) | Central builds the current snapshot from account/role data for the authenticated platform and sends it in chunks. The integration assembles the complete snapshot and replaces its local cache. |
| Relevant account/role change | Whitelist snapshot | Central sends a fresh snapshot to authenticated relay clients configured to use that role scope; deleted scopes yield an empty effective membership rather than a stale old snapshot. |
| Player status snapshot changes | Platform-scoped online-player presence | Central compares successive `STATUS` snapshots and broadcasts player online/offline or username-change presence to connected servers. Clients subscribe to online platform/UUID pairs for profile details. |
| Account change for a subscribed online player | `USER_UPDATE` (platform, username, nickname, role color, roles) | Central recalculates the profile and sends it to matching-platform subscribers only when changed. Subscriptions are removed when the player goes offline or the receiving server disconnects. |
| Message or event routed through a channel | Chat/event content, not copied channel state | The relay fans content out to eligible connected game servers. Discord ingress and webhook egress read the current channel mapping when processing each message/event, so mapping changes apply on the next operation without a mapping cache refresh. |
| Admin panel overview or relay traffic | Administrative view notifications only | The `/api/events` stream polls the overview once per second and emits it when changed; relay traffic is delivered as separate `relay-traffic` events. These are not replicated application state. |

## Account, nickname, and role synchronization

`AccountService` emits two complementary callback families:

- Account changes identify an account UUID. Central uses these to refresh `USER_UPDATE` data for subscribed Minecraft and Hytale identities, keeping platform and UUID paired. When the Discord integration is ready, the same notification schedules reconciliation of the linked Discord member.
- Role-assignment changes identify a role scope, or `null` for a global/broad change. The relay refreshes only clients whose configured whitelist scope is affected, or all clients for a broad change.

Notifications cover the relevant mutations: account link/unlink/merge/delete, nickname set/clear/import, role grant/revoke, whitelist-access revocation, role deletion, role hierarchy changes, role metadata changes, and server-scope deletion. Discord's initial member scan imports current effective names before the account synchronizer starts. Thereafter nickname update events import changes as they happen.

Mapped Discord role assignments are bidirectional: a Discord role add/remove changes the corresponding Baseline assignment, while an account reconciliation adds or removes mapped Discord roles to match the account's Baseline roles. Linking a role mapping explicitly synchronizes accounts for the newly mapped Discord role. Mapped role names and colors flow from Discord into Baseline role definitions; role priority remains Baseline-managed.

On startup, mapped role definitions and linked accounts are reconciled. While the integration is running, a scheduled task repeats both reconciliations every five minutes. This repairs drift from missed Gateway events or failed one-off updates. Missing roles, inadequate bot permissions, hierarchy restrictions, and API failures are reported through Discord warnings; a failed individual REST operation is not treated as a successful sync.

Unlinking a Discord identity has a separate cleanup path: the bot removes every role ID that is currently in the Baseline-to-Discord role mapping. It deliberately preserves the account's Baseline roles. Removing a role mapping stops that role from being managed by subsequent account reconciliation (unless it remains mapped elsewhere); it does not itself clean up the former Discord role on all members. Deleting a mapped Discord role is not automatically converted into an unlink; reconciliation reports the missing role and the mapping must be repaired.

## Whitelist snapshots and online profiles

Each authenticated relay connection declares its game platform, whitelist role, and scope (by default, its own server and the `whitelist` role). Central calculates authorized identities only for that platform from current Baseline role assignments. A server receives a full, chunked snapshot after registration and on `WHITELIST_REQUEST`; relevant account/role callbacks send replacement snapshots after changes.

The integration assembles all chunks before replacing its whitelist cache. The cache stores the allowed UUIDs and the accompanying nickname/color profile on disk for use while Central is unavailable. A replacement snapshot also identifies revoked entries so the platform adapter can react to access removal. Login checks are separate from snapshots: `PLAYER_LOGIN_CHECK` evaluates the current Central database at login time and returns the current platform-scoped authorization and profile. See [the client cache](../common/networking/src/main/java/eu/hexasis/baseline/client/whitelist/Cache.java) and [relay implementation](../central/bootstrap/src/main/java/eu/hexasis/baseline/central/RelayClientConnection.java).

For online display profiles, an integration first receives an initial online-player snapshot, then receives presence deltas. It requests `USER_SUBSCRIBE` for each online platform/UUID pair; Central sends `USER_UPDATE` with account-derived nickname, role color, and roles. Account and role-profile changes refresh those subscriptions. This profile path is distinct from the whitelist snapshot and login authorization paths.

## Discord status channels and chat routes

If the Discord status category is configured, `StatusManager` reconciles all registered servers at startup, after server registry changes, and once per minute. It creates or repairs the mapped voice channel in that category, updates its name/status, removes orphaned managed channels, and removes stale status-channel mappings for unregistered servers. Runtime server connect/disconnect and lifecycle/status frames update the cached channel immediately; the periodic pass repairs deleted or moved channels and drift in the registry mapping. The reconciler is stopped when the Discord integration closes.

Channel mappings are routing data, not a replicated cache. Discord messages resolve their Discord channel ID against the current Baseline-channel mapping; outbound chat, event, and image webhook delivery resolves the webhook from the current mapping. Delivery failures are tracked for the admin panel and temporary Discord/network failures are retried, but chat messages themselves are not replayed as a state synchronization process. Mapping and webhook details are stored in Central; the Discord integration must be available for Discord delivery.

## Other live queries and notifications

- `PLAYER_LOGIN_CHECK` returns current platform-specific access/profile data for a login instead of relying only on a possibly older local snapshot.
- `MENTION_QUERY` reads current account/profile suggestions on demand; the client may keep a bounded, in-memory color cache for rendering suggestions.
- Chat and server events are relayed as live content. They are not long-lived replicated state. Channel scope checks determine which connected servers receive chat and events. Private messages, mentions, and image uploads remain Minecraft/client-only features and are not implemented by the Hytale adapter.
- The admin panel's `overview` and `relay-traffic` server-sent events are observability updates. The overview stream polls for changes, relay traffic events use a bounded queue, and both are scoped to active authenticated browser sessions.

## Maintaining this guide

When adding a synchronized object or changing a trigger:

1. Update the source-of-truth mutation and its `AccountService` notification (including the narrowest applicable role scope).
2. Update the receiving integration and its startup/reconnect/periodic reconciliation path where one exists; do not rely only on a transient Gateway event for recoverability.
3. If the receiver caches a snapshot, verify that deletion/revocation is represented and that replacement snapshots are applied atomically.
4. Add or update tests for the trigger and its destination, then update the matrix above and the relevant frame details in [PROTOCOL.md](PROTOCOL.md).

Key implementation points include [Central account notifications](../central/application/src/main/java/eu/hexasis/baseline/central/stores/AccountService.java), [relay snapshots and subscriptions](../central/bootstrap/src/main/java/eu/hexasis/baseline/central/RelaySocketServer.java), [the shared server runtime](../common/gameserver/src/main/java/eu/hexasis/baseline/server/runtime/ServerRuntime.java), [Discord account reconciliation](../central/discord/src/main/java/eu/hexasis/baseline/discord/AccountSynchronizer.java), [Discord status reconciliation](../central/discord/src/main/java/eu/hexasis/baseline/discord/StatusManager.java), and [the relay client](../common/networking/src/main/java/eu/hexasis/baseline/client/connection/RelayConnection.java).