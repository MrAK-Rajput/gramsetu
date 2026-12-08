# GEMINI.md — Antigravity-specific notes

`AGENTS.md` is the primary instruction file; follow it completely. This file only adds Antigravity-specific behaviour.

- Rules live in `.agents/rules/` (flat folder of `.md` files). Workflows live in `.agents/workflows/`. Skills live in `.agents/skills/<name>/SKILL.md`.
- Before coding, produce a short plan artifact: task ID, files to touch, docs to update, tests to add. Wait for human approval for anything touching schema, auth, sync protocol, CI or dependencies.
- Keep Artifacts (plans, walkthroughs) consistent with `docs/agent/TASKS.md`; do not create parallel task lists.
- When using the browser or terminal, never run commands outside the repo directory and never run destructive commands.
- End every session with the `handoff` workflow.
