# Git workflow rules
- Follow `docs/git/BRANCHING.md` and `docs/git/COMMIT_CONVENTION.md`.
- Never commit directly to `main`; never force-push shared branches; never rewrite published history.
- Branch name: `feature/T-123-short-name`, `fix/...`, `docs/...`, `chore/...`.
- Conventional Commits with scope = module: `feat(backend): add grievance idempotency key check`.
- One logical change per commit; commit tests with the code they cover.
- Before opening a PR: rebase/merge latest `main`, run lint + tests, fill the PR template.
- Do not commit generated build outputs, model weights, `.env`, or large binaries (use `data/` pointers or release assets).
