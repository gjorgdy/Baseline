# Web Admin

`web-admin` provides the loopback-only HTTP panel module used by the central server. It serves a static dashboard and a same-origin JSON endpoint for named administrative actions. Operators use dedicated forms; the panel does not accept command text.

The central application enables the panel by default at `http://127.0.0.1:25580`. The module has no dependency on central persistence; it accepts an `AdminPanelService` implementation from the application that embeds it.

The panel exposes administrative actions without remote authentication, so it only accepts loopback bind addresses. Use a trusted local browser or a secure SSH tunnel rather than changing the bind address.

Run module tests from the repository root:

```powershell
.\gradlew.bat :web-admin:test
```