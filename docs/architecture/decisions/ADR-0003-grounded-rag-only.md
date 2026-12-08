# ADR-0003: Grounded RAG only; no autonomous high-risk advice
- **Status:** Accepted (from project synopsis)
- **Date:** 2026-12-09

## Context
Hallucinated or stale scheme/agronomic advice can harm users.

## Decision
AI limited to RAG over verified documents with citations and timestamps, speech/translation, and complaint categorisation; refuse and escalate when ungrounded.

## Consequences
Lower coverage but higher safety; requires curated corpus, verification workflow and golden-set evaluation.
