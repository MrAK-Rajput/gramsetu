# Deployment
Status: a free-tier synthetic-data demo path is documented in [Developer Deployment Guide](../dev/DEPLOYMENT.md). It uses Render Free for the backend, AI service, and web-admin, plus Supabase Free for PostgreSQL/PostGIS/pgvector and private S3-compatible storage. The existing Docker Compose + Caddy stack remains available for a self-hosted demo.

Free cloud hosting is not production-ready for civic personal data: services sleep, disks are ephemeral, free quotas are limited, and the database/storage provider does not supply production backup/SLA guarantees on these plans. Use synthetic data only. Production requires a separately approved privacy, security, reliability, and hosting review. Keep all secrets in service secret settings or ignored local env files, never in the repository. Review database migrations before deployment; the demo API container applies Alembic revisions on startup.

Android is distributed as a signed APK/AAB with the HTTPS API URL configured at build time; keep the signing keystore and passwords outside the repository.

## Release log
| Version | Date | Environment | Notes |
|---|---|---|---|
| 0.x demo | 2026-12-15 | Render Free + Supabase Free | Documented deployment path; hosted account deployment and provider smoke test remain pending |
