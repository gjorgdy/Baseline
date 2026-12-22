# TODO

Completed tasks are archived in [TODO-ARCHIVE.md](.docs/TODO-ARCHIVE.md); unresolved tasks remain below.

## Pending

- Diagnose and fix the 1.0.3 Jar Release Docker image build failure. GitHub Actions run `50932593420` confirms module tests and JAR packaging succeeded, but “Build and publish Central image” failed and release creation was skipped. Local `:central:bootstrap:installDist` succeeds; full action logs remain inaccessible, and the Docker Desktop Linux engine is unavailable for reproducing the image build. Need the full Buildx logs or an available Docker engine before identifying the cause.
- Investigate and fix the lack of server status messages from the Fabric mod. Code review found the Fabric lifecycle/tick hooks and `STATUS` handling in place; forced `:common:gameserver:test`, `:minecraft:shared:test`, and `:minecraft:fabric:build` all pass, but no defect was reproduced. Need Fabric server logs from startup through relay connection and corresponding Central connection/status logs to diagnose the running server.
