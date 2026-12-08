# Branching
- `main`: protected, always releasable; changes only via reviewed PR; CI must pass.
- Branches: `feature/T-123-name`, `fix/T-123-name`, `docs/name`, `chore/name`, `hotfix/name`.
- Short-lived branches; sync with `main` regularly (`.agents/workflows/sync-main.md`).
- Merge strategy: squash-merge PRs with a Conventional Commit title.
- Releases are annotated tags `vX.Y.Z` on `main`.
- Agents: never push to `main`, never force-push, never delete remote branches.
