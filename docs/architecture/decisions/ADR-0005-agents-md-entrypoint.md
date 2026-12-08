# ADR-0005: AGENTS.md as the cross-tool agent instruction entry point
- **Status:** Accepted (from project synopsis)
- **Date:** 2026-12-09

## Context
Multiple AI tools may work on the repo (Antigravity and others).

## Decision
AGENTS.md is the primary instruction file, with GEMINI.md only for Antigravity-specific notes and detailed rules in .agents/rules/.

## Consequences
One source of truth for agent behaviour; keep AGENTS.md short and link to docs.
