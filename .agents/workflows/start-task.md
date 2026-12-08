---
description: Begin a task safely with full context
---
1. Run `git status`; if there are uncommitted changes, stop and ask.
2. `git checkout main && git pull`; create branch `feature/<task-id>-<short-name>` (see `docs/git/BRANCHING.md`).
3. Read `docs/agent/PROJECT_STATE.md`, `TASKS.md`, `HANDOFF.md`, `docs/dev/LESSONS.md`.
4. Read the docs referenced by the task (acceptance criteria in `docs/product/USER_STORIES.md`).
5. Produce a plan: files to change, tests to add, docs to update, risks. If it touches schema/auth/sync/CI/dependencies, wait for human approval.
6. Mark the task `IN PROGRESS` in `docs/agent/TASKS.md`.
