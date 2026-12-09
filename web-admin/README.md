# Web Admin

`web-admin` provides the loopback-only management workspace used by the central server. Its navigation separates overview, account directory, server inventory, role management, Discord connections, and live operations. Resource lists use inline editable fields; create buttons add draft rows that can be completed or cancelled in place. Discord and Minecraft account identities can be added from their respective tables, with Minecraft links accepting either a username or UUID; existing identities can be unlinked from the same tables. Roles can be removed from the directory and added through a pop-up form with a complete role dropdown; selected account details retain the merge action. Server names and profile picture URLs are editable in separate columns, and server connection tokens can be reset from each server row; the new one-time token is shown in a copyable dialog rather than retained in the action log. Role management shows parent-child inheritance as a nested tree with no configured depth limit, and each role row has a parent dropdown with a None option saved alongside its editable details. Operations channel/server destinations are selected from dropdowns populated with configured channels and available servers. A five-entry action log in the sticky header keeps recent operation outcomes visible while navigating the dashboard. The panel does not accept command text.

The central application enables the panel by default at `http://127.0.0.1:25580`. The module has no dependency on central persistence; it accepts an `AdminPanelService` implementation from the application that embeds it.

The dashboard receives overview changes automatically over a same-origin Server-Sent Events connection and reconnects if the connection drops. The existing overview API remains available for clients and immediate post-action updates.

Use the header theme selector to switch between the Blade Runner terminal, Minecraft-inspired, Cyberpunk 2077 quickhack-inspired, 90s Minimal, Clean, AMOLED, Liquid Ass, Future Aero, and Ice Cubes themes. Clean Dark is the default and uses a simple high-contrast dark palette with larger text for readability; Clean Light is also available. AMOLED provides a true-black background with layered dark surfaces, high-contrast text, and a restrained cyan accent. Liquid Ass adds glossy translucent surfaces, rounded shapes, and a vivid slime-green accent, while Future Aero uses luminous blue glass surfaces and chrome-like highlights. Ice Cubes brings frosted glass surfaces with layered cyan, glacier blue, mint, lilac, and rose reflections. The selected theme is saved in a one-year browser cookie, and each visual theme is served as a separate stylesheet over the shared layout styles.

The panel exposes administrative actions without remote authentication, so it only accepts loopback bind addresses. Use a trusted local browser or a secure SSH tunnel rather than changing the bind address.

Run module tests from the repository root:

```powershell
.\gradlew.bat :web-admin:test
```