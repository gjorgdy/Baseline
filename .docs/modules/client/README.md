# Client

`client` provides loader-independent client and relay functionality used by both Minecraft integrations. It contains connection management, chat and event presentation policies, nickname and whitelist support, image uploads, and chat image/link previews.

The module depends on `core`, uses JCodec for MP4 preview decoding, and supports WebP chat previews through ImageIO. It renders Discord emoji images, accepts clipboard image uploads, and discovers direct GIF/video media from providers such as Tenor and Giphy. It does not depend on Fabric, NeoForge, or Minecraft APIs.

Run its unit tests from the repository root:

```powershell
.\gradlew.bat :client:test
```

Run JMH benchmarks for chat-link/media-preview preparation and PNG decoding with `.\gradlew.bat :client:jmh`. Results are written to `build/results/jmh/`; they are intended for same-machine comparisons, not as cross-machine performance guarantees.