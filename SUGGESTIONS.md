# Suggestions

Ideas for improving Baseline and its development workflow. These are proposals, not committed requirements.

## Central server and operations

1. Add a readiness endpoint that reports relay, database, and Discord connectivity separately. Operators could identify which dependency is unhealthy without inferring it from a generic server status.
2. Provide an authenticated diagnostic bundle with redacted configuration, runtime versions, and recent health events. Support requests could include one safe, consistent bundle instead of requiring users to gather scattered logs manually.
3. Add configurable retention and archival policies for chat, relay, and player-session statistics. Administrators could control database growth while retaining older records when they are needed for historical analysis.
4. Provide an automated, verified backup and restore workflow for the central SQLite database. A scheduled restore check would show that backups are usable before an outage makes recovery urgent.
5. Add configurable rate limits per account and server, with clear metrics when limits are reached. This could contain abusive traffic while helping administrators distinguish throttling from a connectivity failure.
6. Expose central-server metrics in a format compatible with common monitoring systems. Operators could graph connection counts and request rates in their existing dashboards without custom polling.
7. Add configurable alerting for repeated relay disconnects, Discord outages, and database failures. Administrators could learn about sustained service problems before players report them.

## Discord and relay

8. Allow administrators to route different event types to separate Discord channels. Join and leave notices could go to a status channel while ordinary chat remains in the main community channel.
9. Add optional synchronization of message edits and deletions between Discord and Minecraft. Corrected or removed messages could stay consistent across both platforms instead of leaving stale copies.
10. Add per-server controls for attachment size, allowed media types, and image-proxy behavior. Different servers could apply appropriate upload limits without imposing one policy on the whole network.
11. Provide a dry-run mode for Discord configuration changes before they affect live traffic. Administrators could preview which channels and event types a change would affect before saving it.

## Minecraft clients and mods

12. Add an in-game diagnostics screen for connection state, upload queue, and media-preview status. Players could identify whether a missing preview is waiting for upload, download, or rendering without searching log files.
13. Let players configure media-preview limits and animation behavior without editing files manually. A player on a slower device could lower preview resource use from a familiar settings screen.
14. Add configurable key bindings for screenshot sharing and other frequently used client actions. Players could avoid conflicts with existing controls by choosing their preferred shortcuts.
15. Display a concise in-game warning when the installed client and server protocol versions are incompatible. The warning could explain why features are unavailable before a player starts troubleshooting unrelated settings.
16. Add localization support for client messages, image-sharing screens, and configuration labels. Translators could make the mod usable for players who do not prefer English.
17. Provide an optional accessibility mode for chat previews, including reduced animation and adjustable text contrast. Players sensitive to motion or low-contrast UI could tune previews to their needs.
18. Make client-side caches and pending uploads observable through a safe, user-triggered debug report. A report could help diagnose a stuck upload while excluding signed URL query parameters and other sensitive data.
19. Add compatibility tests for supported Minecraft, Fabric, and NeoForge version combinations. A test matrix could catch loader-specific regressions before a release reaches players.

## Development and maintainability

20. Generate protocol documentation and validation code from one versioned schema to reduce drift. Updating a message field once could keep both the reference docs and validators aligned.
21. Add architecture decision records for cross-module contracts and significant dependency choices. Future contributors could understand the reasons behind constraints without reconstructing the history from commits.
22. Create reusable integration-test fixtures for relay connections, Discord events, and Minecraft payloads. New tests could focus on behavior instead of repeatedly rebuilding protocol setup and test data.
23. Document a repeatable local development environment, including test data, service startup, and troubleshooting steps. A new contributor could run the project and its tests with fewer environment-specific surprises.