---
description: Finish a task: verify, document, commit, PR
---
1. Run lint + tests for every touched module (commands in `AGENTS.md`). Fix failures; do not weaken tests.
2. Walk through `docs/testing/DEFINITION_OF_DONE.md`.
3. Update docs per `.agents/rules/docs-update.md`, `CHANGELOG.md`, `docs/agent/PROJECT_STATE.md` and `TASKS.md`.
4. Append an entry to `docs/audit/AGENT_ACTIVITY_LOG.md`.
5. Commit with Conventional Commits; push the branch; open a PR with the template (flag AI-authored).
6. Run the `handoff` workflow.
