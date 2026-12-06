# Core

`core` contains the platform-independent Baseline wire protocol: message models, validation, and JSON encoding/decoding shared by the relay, client library, Discord integration, and Minecraft adapters. It is a Java library, not a runnable application.

The module exposes Gson as an API dependency because its public protocol types use Gson JSON values. It has no project-module dependencies.

Run its unit tests from the repository root:

```powershell
.\gradlew.bat :core:test
```