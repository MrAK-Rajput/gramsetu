# Environment Variables
Names and meanings only — never real values. Mirror `.env.example`.
| Variable | Used by | Meaning |
|---|---|---|
| APP_ENV | all | development / staging / production |
| DATABASE_URL | backend | PostgreSQL async URL |
| JWT_SECRET, JWT_ACCESS_TTL_MIN | backend | Token signing key and lifetime |
| OBJECT_STORAGE_* | backend | S3-compatible endpoint, bucket, credentials |
| AI_SERVICE_URL | backend | Internal URL of AI service |
| BHASHINI_USER_ID, BHASHINI_API_KEY | ai-service | BHASHINI credentials |
| EMBEDDING_MODEL | ai-service | Embedding model identifier |
| LLM_PROVIDER, LLM_API_KEY | ai-service | Grounded summarisation provider (chosen by ADR) |
