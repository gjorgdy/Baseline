# Central Discord Adapter

Gradle module `:central:discord` implements the optional JDA integration for Discord chat and event relay, account and role synchronization, commands, and webhook delivery. It consumes application-owned contracts and does not depend on the runnable bootstrap or SQLite implementation.

**Direct project dependencies:** `:central:application` and `:common:protocol`.

Run its tests from the repository root with `.\gradlew.bat :central:discord:test`.

See the [Discord integration guide](../../.docs/modules/discord/README.md) and root [README](../../README.md).