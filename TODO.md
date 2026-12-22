# TODO

Completed tasks are archived in [TODO-ARCHIVE.md](.docs/TODO-ARCHIVE.md); unresolved tasks remain below.

## Pending

- Diagnose and fix the 1.0.3 Jar Release Docker image build failure: module tests and JAR builds passed, but Docker's `:central:bootstrap:installDist` failed with 10 Gradle failures sharing an omitted cause; retrieve the full logs and verify the image build and release complete successfully. Blocked because GitHub denied access to the full workflow logs with HTTP 403; the cause and successful release remain unverified.
- Investigate and fix the lack of server status messages from the Fabric mod. Blocked pending Fabric server logs around startup and status reporting.
