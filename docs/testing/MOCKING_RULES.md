# Mocking Rules
- Do **not** mock the database in backend tests; use a real PostgreSQL/PostGIS container.
- Mock only external boundaries: external Google Gemini APIs (LLM, TTS, ASR, embeddings), object storage (or use MinIO), time, network on Android.
- Android: use fake network layer to simulate offline/flaky/timeouts; never mock Room in DAO/migration tests.
- AI: tests of retrieval use a small fixed corpus; LLM calls are stubbed with recorded responses plus a separate live evaluation run.
- A mock must not hide the behaviour under test (e.g., do not mock the idempotency check).
