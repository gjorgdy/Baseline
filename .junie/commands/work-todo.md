---
description: Work through and archive the repository TODO list.
allowPromptArgument: true
---

Work through all tasks in `TODO.md`. Treat the optional context below as a hint; do not narrow the task list based on it.

Additional context: $prompt

1. Read `AGENTS.md`, all applicable nested `AGENTS.md` files, and `GIT.md` completely. Follow their project, testing, formatting, and commit requirements.
2. Record the starting commit, branch, and working-tree status. Read `TODO.md` and `.docs/TODO-ARCHIVE.md` before planning. Preserve all pre-existing work: never stage, amend, overwrite, or commit changes unrelated to the TODO tasks. If existing changes overlap a task, protect them and ask before proceeding with that task.
3. Inventory every pending TODO item and order the work by dependencies. Complete all actionable, independent tasks; do not stop at the first item that needs clarification. Defer user questions and decisions until the latest practical point, after completing work that does not depend on them. Do not guess at requirements, permissions, secrets, or consequential external actions. Leave blocked tasks pending and record the precise question or blocker.
4. For each task, inspect the relevant code and documentation, make the smallest complete change, and verify it with appropriate tests and formatting checks. For bugs, reproduce the behavior before fixing it when practical and add regression coverage. Follow the required test-trait convention for every new unit test. Do not fix unrelated issues; note them for the final report.
5. Commit each coherent, verified task change atomically, splitting a TODO item into multiple focused commits when warranted by `GIT.md`. Stage only files belonging to that change, use the commit-message format in `GIT.md`, and include Junie's co-author trailer. Do not push, publish, merge, or open a pull request unless a TODO item explicitly requires it and the required authorization is clear.
6. After the work, move only verified completed items out of `TODO.md` into `.docs/TODO-ARCHIVE.md`. Preserve the archive's existing content and style, add a dated section, and retain enough of each item's wording to identify the work completed. Leave incomplete or blocked items in the pending list. Ensure the archive link in `TODO.md` points to the actual archive location.
7. Review the final changes, check formatting and `git diff --check`, and confirm every completed item is archived while every unfinished item remains pending. Commit the archival update as a separate focused commit, following `GIT.md`; never include unrelated pre-existing changes.
8. Report the work completed for each TODO item, relevant commits, tests and checks, and any remaining blockers or deferred questions. Include aggregate task-only statistics for unique files changed and lines added/deleted, measured from the recorded starting commit to the final task commits; exclude unrelated pre-existing changes. Do not claim incomplete work is done.