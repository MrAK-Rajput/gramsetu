# ADR-0002: Modular monolith backend with isolated AI service
- **Status:** Accepted (from project synopsis)
- **Date:** 2026-12-09

## Context
Model inference latency must not block civic workflows.

## Decision
Core transactional APIs live in one FastAPI modular monolith; AI runs as a separate service behind an async boundary with deterministic fallbacks.

## Consequences
Simpler operations than microservices; AI outages degrade gracefully; need clear inter-service contract.
