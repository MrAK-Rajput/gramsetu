# Infrastructure
Docker, Compose, reverse proxy, scripts, and deployment helpers.

## Services (`infra/docker-compose.yml`)
- `postgres`: PostgreSQL 16 with **PostGIS** (`postgresql-16-postgis-3`) and **pgvector** (`postgresql-16-pgvector`) via digest-pinned `infra/postgres/Dockerfile` + `infra/postgres/init.sql` on port `5432`.
- `minio`: S3-compatible object storage, pinned by manifest digest, on port `9000` (API) and `9001` (console).
- `minio-init`: One-shot, digest-pinned init container creating `${OBJECT_STORAGE_BUCKET}` (default `gramsetu-media`).

The optional full-stack `infra/docker-compose.prod.yml` adds the backend API, AI service, web-admin, background worker, and digest-pinned Caddy TLS/reverse proxy. It is intended for a self-hosted demo/VPS with persistent Docker volumes; it is not the Render deployment definition. Exact image references and the refresh procedure are in the [toolchain matrix](../docs/dev/TOOLCHAIN_MATRIX.md).

For a step-by-step Render Free + Supabase Free synthetic-data deployment, free-tier limits, database extension setup, and smoke tests, see [Deployment Guide](../docs/dev/DEPLOYMENT.md). Free cloud plans are not production infrastructure for civic personal data.

## Usage
```bash
docker compose --env-file .env -f infra/docker-compose.yml up -d
```
Validate compose config without starting containers:
```bash
docker compose --env-file .env.example -f infra/docker-compose.yml config
```
Note: MinIO requires `OBJECT_STORAGE_SECRET_KEY` (`MINIO_ROOT_PASSWORD`) to be at least 8 characters (`.env.example` uses `change-me` as a placeholder; set a ≥8-char local password in `.env`).
