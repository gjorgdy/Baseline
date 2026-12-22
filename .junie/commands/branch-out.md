---
description: Create and check out a task branch following GIT.md.
allowPromptArgument: true
---

Create and check out a branch for this task request:

$prompt

1. Read `AGENTS.md` and `GIT.md` completely. Classify the requested work as a feature, bugfix, or hotfix. Use `hotfix` only for a critical issue that the user or project context explicitly identifies as agreed for a hotfix; otherwise use `feature` for new functionality and `bugfix` for correcting existing behavior. If the type is unclear, ask the user.
2. Follow the branch format in `GIT.md`: `<category>/<ticket-tag>-<short-description>`. Use the ticket tag provided in the task/context. If no tag is available, ask the user instead of inventing one. Make the description concise, descriptive, and hyphen-separated.
3. Inspect the current branch, working-tree status, and local branches. Select the appropriate base branch from the task context and `GIT.md` (a relevant `sprint-{i}` branch for sprint work, otherwise `master`). If the correct base is unclear, ask before switching. Never discard, overwrite, or stage existing work; if existing changes could be affected, stop and ask.
4. Confirm the proposed branch name follows `GIT.md` and does not already exist. If it exists, ask how to proceed; do not reset or reuse it without permission.
5. Create the new branch from the selected base and check it out. Verify the current branch name afterward, then report the branch and base used.