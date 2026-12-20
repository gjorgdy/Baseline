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
- [x] Add DI wiring tests for repository selection, multiple listeners, and admin/Discord composition; pass the central build.
- [ ] Pass the full repository build; blocked by pre-existing duplicate `MinecraftGameServerConfigDefaults` packaging in `:minecraft:neoforge:jar`.
