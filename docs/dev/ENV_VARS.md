# Environment Variables
Names and meanings only — never real values. Mirror `.env.example`.
| Variable | Used by | Meaning |
|---|---|---|
| APP_ENV | all | development / staging / production |
| CORS_ORIGINS | backend | Allowed comma-separated web-admin/client origins |
| POSTGRES_USER, POSTGRES_PASSWORD, POSTGRES_DB | infra | PostgreSQL container credentials and database name (must match `DATABASE_URL`) |
| DATABASE_URL | backend | PostgreSQL (+ PostGIS + pgvector) async URL |
| JWT_SECRET, JWT_ACCESS_TTL_MIN, JWT_REFRESH_TTL_DAYS | backend | Token signing key and access/refresh lifetimes |
| OBJECT_STORAGE_* | backend | S3-compatible endpoint, public presign URL (`OBJECT_STORAGE_PUBLIC_URL`), bucket, credentials, and SigV4 region |
| MAX_UPLOAD_SIZE_MB | backend | Maximum compressed media upload size per asset |
| AI_SERVICE_URL, AI_SERVICE_API_KEY | backend, ai-service | Backend-to-AI service URL and shared service auth key; keep the key server-side |
| ENABLE_BACKGROUND_WORKERS, BACKGROUND_WORKER_INTERVAL_SECONDS, FEED_REFRESH_INTERVAL_SECONDS, MEDIA_ORPHAN_MAX_AGE_HOURS | backend | Async voice worker & periodic notice-expiry / feed-refresh / media-TTL intervals |
| IMD_WEATHER_FEED_URL, IMD_WEATHER_API_KEY | backend | Live Open-Meteo (`https://api.open-meteo.com/v1/forecast`) or IMD weather URL & optional key |
| AGMARKNET_MANDI_FEED_URL, AGMARKNET_API_KEY, PUBLIC_FEED_TTL_SECONDS | backend | Live `data.gov.in` Agmarknet mandi price API URL, OGD API key, and feed cache TTL |
| SPEECH_PROVIDER, TTS_MODEL_NAME, ASR_MODEL_NAME, TTS_VOICE_NAME | ai-service | Speech adapter (`gemini` or `local_fallback`), `gemini-3.8-flash-lite-tts` TTS model, `gemini-3.5-flash-lite` audio ASR model, and voice (`Aoede`) |
| EMBEDDING_MODEL, EMBEDDING_DIMENSIONS, FAISS_INDEX_PATH | ai-service | Embedding model identifier (`gemini-embedding-001`), vector dim (`768`), and local FAISS index directory |
| LLM_PROVIDER, LLM_API_KEY, LLM_MODEL_NAME | ai-service | Grounded synthesis & structured triage provider (`gemini`), free-tier API key, and model (`gemini-3.5-flash-lite`) |
| TEST_DATABASE_URL | backend tests only | Optional local disposable PostgreSQL test URL; the test suite refuses non-local hosts because fixtures truncate tables |
