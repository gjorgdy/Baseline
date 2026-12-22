# Common Networking and Client Features

The former `client` module is now split into `:common:networking` and `:common:client`. Networking owns relay connection management, configuration, profile/whitelist caches, and transport-level services; client owns chat presentation, mention and emoji completion, image/link previews, and clipboard image preparation.

`:common:networking` depends on `:common:protocol`; `:common:client` depends on `:common:networking` and `:common:protocol`. Neither depends on Fabric, NeoForge, or Minecraft APIs. Client media features use JCodec for MP4 preview decoding, support WebP previews through ImageIO, render Unicode emoji with pinned Twemoji artwork and optional Discord guild emoji snapshots, accept clipboard uploads, and discover direct GIF/video media from providers such as Tenor and Giphy.

Run its unit tests from the repository root:

```powershell
.\gradlew.bat :common:networking:test :common:client:test
```

Run JMH benchmarks for chat-link/media-preview preparation and PNG decoding with `.\gradlew.bat :common:client:jmh`. Results are written to `build/results/jmh/`; they are intended for same-machine comparisons, not as cross-machine performance guarantees.