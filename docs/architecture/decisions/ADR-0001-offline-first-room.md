# ADR-0001: Offline-first with Room as source of truth
- **Status:** Accepted (from project synopsis)
- **Date:** 2026-12-09

## Context
Rural users face intermittent connectivity and shared low-end phones.

## Decision
Encrypted Room/SQLite is the single source of truth on device; the UI reads only from it; network sync is background and idempotent.

## Consequences
Core flows work in airplane mode; requires sync engine, status badges and freshness timestamps; more client complexity.
