# Commit Convention (Conventional Commits)
`<type>(<scope>): <summary>` — imperative, ≤72 chars. Optional body explains why; footer `Refs: T-123`.
Types: feat, fix, docs, refactor, test, chore, perf, build, ci, revert.
Scopes: android, backend, ai, web, infra, data, docs, agents.
Examples: `feat(android): add outbox entity and worker` · `fix(backend): enforce tenant filter on grievance list` · `docs(architecture): update sync protocol`.
Breaking changes: `!` after type/scope and a `BREAKING CHANGE:` footer.
