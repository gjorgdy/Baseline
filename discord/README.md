# Discord

`discord` is the optional JDA-based integration library. It handles Discord chat relaying, slash commands, account/role/nickname synchronization, webhook delivery, and optional server status channels.

The module depends on `core` and JDA. `AccountStore` defines the persistence-facing contract; the `central` module supplies its adapter, so this module does not depend on central database classes.

Allowlisted guild admins can use `/stats` to view Discord-linked account, channel-link, role-link, and parent-role totals in an embed.

Run its unit tests from the repository root:

```powershell
.\gradlew.bat :discord:test
```