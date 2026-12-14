# Environment Variables
Names and meanings only — never real values. Mirror `.env.example`.
| Variable | Used by | Meaning |
|---|---|---|
| APP_ENV | all | development / staging / production |
| CORS_ORIGINS | backend | Allowed comma-separated web-admin/client origins |
| POSTGRES_USER, POSTGRES_PASSWORD, POSTGRES_DB | infra | PostgreSQL container credentials and database name (must match `DATABASE_URL`) |
| DATABASE_URL | backend, ai-service | PostgreSQL (+ PostGIS + pgvector) async URL |
| JWT_SECRET, JWT_ACCESS_TTL_MIN, JWT_REFRESH_TTL_DAYS | backend | Token signing key and access/refresh lifetimes |
| OBJECT_STORAGE_* | backend | S3-compatible internal endpoint, public presign URL (`OBJECT_STORAGE_PUBLIC_URL`), bucket, credentials |
| MAX_UPLOAD_SIZE_MB | backend | Maximum compressed media upload size per asset |
| AI_SERVICE_URL, AI_SERVICE_API_KEY | backend, ai-service | Internal URL and shared service auth key for AI service |
| SPEECH_PROVIDER, BHASHINI_USER_ID, BHASHINI_API_KEY | ai-service | Speech adapter (`bhashini` or `local_fallback`) and BHASHINI credentials |
| EMBEDDING_MODEL, EMBEDDING_DIMENSIONS, FAISS_INDEX_PATH | ai-service | Embedding model identifier (`gemini-embedding-001`), vector dim (`768`), and local FAISS index directory |
| LLM_PROVIDER, LLM_API_KEY, LLM_MODEL_NAME | ai-service | Grounded synthesis & structured triage provider (`gemini`), free-tier API key, and model (`gemini-3.5-flash-lite`) |
