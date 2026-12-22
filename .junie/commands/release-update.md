---
description: Prepare and publish the next minor release.
allowPromptArgument: true
---

Prepare the next minor release for this repository. Treat the optional release context below as a hint and verify it against the repository changes.

Release context: $prompt

Follow these steps in order:

1. Read `AGENTS.md`, `GIT.md`, `gradle.properties`, `CHANGELOG.md`, and the release/CI workflows under `.github/workflows/`. Follow the repository's current release process and Git conventions.
2. Inspect `git status`, the current branch, remotes, and the current version. If there are pre-existing working-tree changes, a detached HEAD, an ambiguous GitHub remote, or any condition that could cause unrelated work to be included, stop and ask before editing. Do not alter or stage unrelated files.
3. Before changing any file, run the complete module test suite used by `.github/workflows/ci.yml`:

   ```powershell
   .\gradlew.bat --no-daemon :common:protocol:test :common:networking:test :common:client:test :common:gameserver:test :central:application:test :central:sqlite:test :central:discord:test :central:webpanel:test :central:bootstrap:test :hytale:server:test :minecraft:shared:test :minecraft:fabric:test :minecraft:neoforge:test
   ```

   If any test fails, cancel the release immediately: make no edits, commits, pushes, or pull requests. Report the failing task and output.
4. Read the SemVer version from `gradle.properties` and increase only its minor component, resetting patch to `0` (for example, `1.2.3` to `1.3.0`). If the current version is a prerelease or otherwise makes that calculation ambiguous, ask before proceeding. Check that the target version is valid and that the corresponding `v<version>` tag does not already exist.
5. Replace the entire contents of `CHANGELOG.md` with release notes for this version, headed `## [<version>] - <current date>`. Keep only this release's notes; summarize verified changes since the prior release, organized under suitable headings such as `Added`, `Changed`, and `Fixed`. Do not invent changes; ask if the release contents cannot be determined confidently.
6. Review the diff and run the complete module test suite above again. If any test fails, do not commit, push, or create a pull request; report the failure and leave the changes for the user to review.
7. Check `git diff --check`, verify the changelog heading exactly matches the new version, and stage only `gradle.properties` and `CHANGELOG.md`. Commit using the format in `GIT.md`: `UPD: <version>`.
8. If the current branch is `master`, push the commit to its configured GitHub remote. The repository's release workflow publishes from `master`; do not manually create a tag or trigger a publishing workflow. If the current branch is not `master`, push that branch and create a pull request targeting `master` (use `gh` if available). Do not merge the pull request. If pushing or opening the required pull request is unavailable, state exactly what remains and do not claim it succeeded.
9. Report the old and new versions, the test result, the commit, and the push or pull-request URL/status.