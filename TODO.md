# TODO

### Discord and relay

- [ ] Make all Discord commands consistent and use `https://playerdb.co/` to allow account linking by username for both Minecraft and Hytale.

### Dependency injection

- [ ] Use `AccountRepositoryFactory` for Central bootstrap persistence selection while retaining the SQLite runtime provider.
- [ ] Make `BaselineServer` a pure coordinator and move object-graph construction into the composition root.
- [ ] Replace single-slot account, server, and Discord listener setters with add/remove registration that preserves other consumers.
- [ ] Collapse telescoping constructors into canonical constructors or builders.
- [ ] Inject resolvers, clients, statistics services, and Discord listener factories instead of constructing them in convenience constructors.
- [ ] Decouple `CentralAdminPanelService` from concrete `BaselineServer` and static CLI argument handling.
- [ ] Add DI wiring tests for repository selection, multiple listeners, and admin/Discord composition, then run central and full builds.
