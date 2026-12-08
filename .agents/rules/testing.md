# Testing rules
- Follow `docs/testing/TEST_STRATEGY.md` and `MOCKING_RULES.md`.
- Every feature has tests derived from the acceptance criteria in `docs/product/USER_STORIES.md`.
- Write the failing test first for bug fixes.
- Backend: pytest with a real PostgreSQL/PostGIS test container for DB logic; do not mock the database.
- Android: unit tests for ViewModels/use cases/repositories; instrumented tests for Room, outbox and sync; always include an airplane-mode scenario.
- AI: golden-set evaluation for classifier and RAG faithfulness; tests must prove "no source → refusal/escalation".
- Never weaken or delete a test to make it pass; explain in the PR if a test is legitimately changed.
