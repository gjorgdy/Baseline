# Client

`client` provides loader-independent client and relay functionality used by both Minecraft integrations. It contains connection management, chat and event presentation policies, nickname and whitelist support, image uploads, and chat image/link previews.

The module depends on `core` and uses JCodec for MP4 preview decoding. It does not depend on Fabric, NeoForge, or Minecraft APIs.

Run its unit tests from the repository root:

```powershell
.\gradlew.bat :client:test
```