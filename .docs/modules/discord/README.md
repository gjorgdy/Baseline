# Central Discord Adapter

`:central:discord` is the optional JDA-based integration library. It handles Discord chat relaying, slash commands, account/role/nickname synchronization, webhook delivery, and optional server status channels.

The live Overview's Discord member count requires the Server Members and Presence privileged gateway intents to be enabled for the bot application in the Discord Developer Portal.

The module depends on `:central:application`, `:common:protocol`, and JDA. `AccountStore` defines the persistence-facing contract in the application module; `:central:bootstrap` supplies the SQLite-backed service composition, so this module does not depend on persistence implementation classes.

Central reads Discord integration settings from `DISCORD_*` variables in `.env` or the process environment. Explicit environment assignments override stored values field by field; the web panel disables those fields and explains that `.env` is authoritative, while unassigned fields remain editable in panel settings.

Allowlisted guild admins can use `/stats` to view Discord-linked account, channel-link, role-link, and parent-role totals in an embed.

Allowlisted guild admins can use `/baseline account link discord-user platform platform-username` to link by Minecraft or Hytale username, or `/baseline account link-id discord-user platform platform-id` to link by UUID. The platform option suggests platforms currently bound to registered servers; username resolution uses PlayerDB. `/baseline account unlink platform platform-name platform-uuid` removes a platform identity by username, UUID, or both, and `/baseline account unlink-for discord-user platform` removes that platform identity from the selected Discord user's account without deleting other links.

Allowlisted guild admins can use `/baseline account import` to import non-bot guild members as Baseline accounts. The optional `role` argument limits the import to members with that Discord role; enabling `link-minecraft` also links a Minecraft account when the member's effective Discord nickname resolves through PlayerDB. Existing links to a different Discord user are left unchanged.

Global role and channel mappings use `<central-server-id>/<id>`; `*/<id>` remains accepted as a compatibility alias. Server-scoped mappings continue to use `<server-id>/<id>`. The `/baseline channel link` and `/server channel link` commands accept an optional `display-name`; the configured central channel reference (for example, `baseline/general`) remains accepted as an alias for the global channel.

Minecraft image uploads are sent to the mapped Discord webhook before the central relay publishes an image-share notice. The notice uses Discord's validated media-proxy URL; if Discord rejects the upload or returns no usable proxy URL, no notice is sent.

Chat, event, and image webhook deliveries are tracked in a bounded runtime history with retry timestamps and redacted terminal diagnostics. Transient failures are retried up to three attempts; Discord permission/access rejections are not retried. The status snapshots contain the operation and channel only, never message content or webhook credentials.

Run its unit tests from the repository root:

```powershell
.\gradlew.bat :central:discord:test
```