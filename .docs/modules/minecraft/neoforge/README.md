# Minecraft NeoForge

This module adapts Baseline's shared client, protocol, and Minecraft runtime libraries to NeoForge, registering the Minecraft server/client hooks and mixins for chat, events, nicknames, whitelist checks, image sharing, media previews, and mention completion. Its mod metadata targets NeoForge 1.21.1.

It packages `core`, `client`, `minecraft:shared`, and the client preview runtime dependencies into the mod artifact. Java 21 is the runtime target for Minecraft 1.21.1. Gradle builds from the repository root require JDK 25 or newer because root configuration resolves Fabric Loom, even when building only this module.

Build the mod from the repository root:

```powershell
.\gradlew.bat :minecraft:neoforge:build
```

Mention suggestions use NeoForge play payloads from the client to its game server and back; the server proxies bounded prefix queries through its authenticated central relay connection. Minecraft's native command-suggestion UI displays matching offline and online Discord-linked accounts. Both the client and a compatible NeoForge server must have Baseline installed; unsupported servers keep ordinary chat behavior without autocomplete.

The NeoForge development `runClient` uses DevAuth for Microsoft account login, enabled by default for that run only. Configure a default account alias in DevAuth's `config.toml` (`defaultAccount = "main"` and an `[accounts.main]` entry with `type = "microsoft"`), or select an alias for one launch with `-Pdevauth.account=main`, replacing `main` with an alias configured in that file. On first login, DevAuth may ask you to complete OAuth; it stores tokens locally, separate from Fabric's DevAuth Neo cache. Do not commit or share the token file. The published mod does not bundle DevAuth.

For example, launch NeoForge with a configured `main` account using:

```powershell
.\gradlew.bat :minecraft:neoforge:runClient -Pdevauth.account=main
```

See the primary [README](../../../../README.md) for development-server and installation instructions, and the [vanilla-client compatibility checklist](../COMPATIBILITY.md) for the join test.