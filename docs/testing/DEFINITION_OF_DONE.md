# Definition of Done
A task is done only when ALL apply:
- [ ] Acceptance criteria of linked user stories are met
- [ ] Tests written and passing (unit + relevant integration/instrumented); no tests weakened
- [ ] Lint, type-check and formatting pass for touched modules
- [ ] Offline behaviour verified (client/sync work) including airplane mode
- [ ] RBAC/tenant isolation verified (backend work)
- [ ] AI work: golden sets re-run, grounding/refusal behaviour verified
- [ ] Security/privacy rules respected (no secrets, no PII logs, consent where needed)
- [ ] Docs updated in the same PR (`.agents/rules/docs-update.md`); `CHANGELOG.md` updated
- [ ] `PROJECT_STATE.md`, `TASKS.md`, `AGENT_ACTIVITY_LOG.md` updated; handoff written
- [ ] PR opened with template; reviewed (AI-authored work reviewed by a human)
