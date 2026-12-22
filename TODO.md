# TODO

Completed tasks are archived in [TODO-ARCHIVE.md](.docs/TODO-ARCHIVE.md); unresolved tasks remain below.

## Pending

- Diagnose and verify the 1.0.3 Jar Release Docker image build failure. GitHub Actions run `50932593420` shows the clean Docker build configures `:minecraft:fabric` and receives Maven Central `429 Too Many Requests` while resolving `net.litetex.mcm:dev-auth-neo:1.2.1` and nine other artifacts. The Dockerfile now uses Gradle `--configure-on-demand` for Central-only `installDist` (commit `7b659b7`); the local task passes and a dry run confirms Fabric is not configured. A full Buildx image build and release verification remain outstanding because Docker Desktop's Linux engine is unavailable locally.
- Investigate and fix the lack of server status messages from the Fabric mod. Code review found the Fabric lifecycle/tick hooks and `STATUS` handling in place; forced `:common:gameserver:test`, `:minecraft:shared:test`, and `:minecraft:fabric:build` all pass, but no defect was reproduced. Need Fabric server logs from startup through relay connection and corresponding Central connection/status logs to diagnose the running server.
