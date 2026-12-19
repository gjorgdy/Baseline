# TODO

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
- [ ] Make all Discord commands consistent and use `https://playerdb.co/` to allow account linking by username for both Minecraft and Hytale.

### Development and maintainability

- [x] Add a CI workflow that runs focused tests for every module and a full multi-loader build on pull requests. Contributors would get early, repeatable feedback when a change breaks one platform but not another.
- [x] Add static analysis checks for dependency vulnerabilities, formatting, and common Java mistakes. Automated checks could catch preventable quality and security issues before code review.
- [x] Add performance benchmarks for chat rendering, image decoding, and high-volume relay message handling. Baseline measurements would reveal regressions that functional tests do not detect.
- [x] Remove the `:central:bootstrap` -> `:common:gameserver` dependency.

### Dependency injection

- [ ] Use `AccountRepositoryFactory` for Central bootstrap persistence selection while retaining the SQLite runtime provider.
- [ ] Make `BaselineServer` a pure coordinator and move object-graph construction into the composition root.
- [ ] Replace single-slot account, server, and Discord listener setters with add/remove registration that preserves other consumers.
- [ ] Collapse telescoping constructors into canonical constructors or builders.
- [ ] Inject resolvers, clients, statistics services, and Discord listener factories instead of constructing them in convenience constructors.
- [ ] Decouple `CentralAdminPanelService` from concrete `BaselineServer` and static CLI argument handling.
- [ ] Add DI wiring tests for repository selection, multiple listeners, and admin/Discord composition, then run central and full builds.