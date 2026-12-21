# TODO

### Discord and relay

- [x] Make all Discord commands consistent and use `https://playerdb.co/` to allow account linking by username for both Minecraft and Hytale.

### Dependency injection

- [x] Use `AccountRepositoryFactory` for Central bootstrap persistence selection while retaining the SQLite runtime provider.
- [x] Make `BaselineServer` a pure coordinator and move object-graph construction into the composition root.
- [x] Replace single-slot account, server, and Discord listener setters with add/remove registration that preserves other consumers.
- [x] Collapse telescoping constructors into canonical constructors or builders.
- [x] Inject resolvers, clients, statistics services, and Discord listener factories instead of constructing them in convenience constructors.
- [x] Decouple `CentralAdminPanelService` from concrete `BaselineServer` and static CLI argument handling.
- [x] Add DI wiring tests for repository selection, multiple listeners, and admin/Discord composition; pass central and full repository builds.

### Web Panel
- [ ] Refactor the web panel to use a more consistent and reusable styling approach. Use a library like Tailwind if deemed practical considering the themes.
- [ ] Refactor the web panel to follow DRY and avoid code duplication.
- [ ] Fix the filter panel on the links page not being the full width.
- [ ] Make network errors more user-friendly - make them show up as notifications.
- [ ] Add some slight transitions between pages; a simple crossfade effect.

### Database

- [ ] Enforce referential integrity for global roles and channels.
  - Replace nullable `server_id` composite foreign keys in `user_roles`, `role_parents`, `discord_role_mappings`, and `discord_channel_mappings` with non-null surrogate keys or separate global tables.
  - SQLite skips these foreign-key checks and cascades for global rows where `server_id IS NULL`; repository cleanup currently compensates, but the schema does not guarantee integrity.
  - Ensure global role/channel deletion also removes dependent assignments, parent links, and Discord mappings.
  - Ensure global roles still keep their scope after the central server id is changed.
- [ ] Remove the redundant `user_links_by_user` index.
  - Drop it from schema initialization and migration recreation; retain `user_links_by_user_platform`, which covers user-only and user/platform lookups.
  - Verify the affected query plans after migration.
- [ ] Define server-deletion and statistics retention policy.
  - Decide whether player sessions and relay metrics are retained, purged, or anonymized when a server is deleted, including reserved and historical source IDs.
  - Implement the chosen policy in `deleteServer`; do not add cascading foreign keys blindly.
  - Centralize the duplicated 180-day retention settings.
- [ ] Introduce versioned SQLite migrations.
  - Track the schema version with `PRAGMA user_version` and move the ad hoc migration methods into ordered, transactional migrations.
  - Test upgrades from existing database versions, including identity-platform and server-platform changes.
- [ ] Strengthen player-session timestamp constraints.
  - Add or check `last_seen_at >= started_at` and define and enforce the intended `ended_at`/`last_seen_at` relationship.
  - Validate existing data and handle out-of-order server observations before enabling the constraints.

### Release
- [ ] Implement a central semver system in gradle.properties and propagate it to all modules.
- [ ] Auto release on pushing a new version number to the master branch.
- [ ] Update the Github actions to build a Docker image and push it to the Github registry.
- [ ] Update the Github actions to build and release the central server and the game mods as jar files.
  - Use CHANGELOG.md for the changelog.
