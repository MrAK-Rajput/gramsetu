# Contributing

Applies to humans and AI agents equally.

1. Pick a task from `docs/agent/TASKS.md` (or open an issue using the templates).
2. Branch from latest `main`: `feature/<task-id>-short-name` (see `docs/git/BRANCHING.md`).
3. Make small commits using Conventional Commits (`docs/git/COMMIT_CONVENTION.md`).
4. Add/adjust tests; update docs in the same PR (`.agents/rules/docs-update.md`).
5. Run lint + tests for every touched module; confirm `docs/testing/DEFINITION_OF_DONE.md`.
6. Open a PR using the template; request review. `main` is protected and requires review.
7. AI-authored changes must be flagged in the PR template and reviewed with `docs/audit/CODE_REVIEW_CHECKLIST.md`.

Security issues: follow `SECURITY.md`, do not open public issues.
