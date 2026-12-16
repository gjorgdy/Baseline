# Central Web Panel

Gradle module `:central:webpanel` provides the embedded HTTP/API management panel and its Svelte frontend. It accepts the `AdminPanelService` contract from `:central:application`; the SQLite adapter and runtime composition are supplied by `:central:bootstrap`.

**Direct project dependencies:** `:central:application`.

Run its Java and frontend tests from the repository root with `.\gradlew.bat :central:webpanel:test`.

See the [web panel guide](../../.docs/modules/web-admin/README.md) and root [README](../../README.md).