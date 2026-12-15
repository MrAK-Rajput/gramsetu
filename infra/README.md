# infra
Docker, docker compose, scripts and deployment helpers.

**Status:** Local dev stack scaffolded (`T-010`).

## Services (`infra/docker-compose.yml`)
- `postgres`: PostgreSQL 16 (`postgres:16`) with **PostGIS** (`postgresql-16-postgis-3`) and **pgvector** (`postgresql-16-pgvector`) via `infra/postgres/Dockerfile` + `infra/postgres/init.sql` on port `5432`.
- `minio`: S3-compatible object storage (`cgr.dev/chainguard/minio:latest`) on port `9000` (API) and `9001` (console).
- `minio-init`: One-shot init container (`cgr.dev/chainguard/minio-client:latest`) creating `${OBJECT_STORAGE_BUCKET}` (default `gramsetu-media`).

## Usage
```bash
docker compose --env-file .env -f infra/docker-compose.yml up -d
```
Validate compose config without starting containers:
```bash
docker compose --env-file .env.example -f infra/docker-compose.yml config
```
Note: MinIO requires `OBJECT_STORAGE_SECRET_KEY` (`MINIO_ROOT_PASSWORD`) to be at least 8 characters (`.env.example` uses `change-me` as a placeholder; set a ≥8-char local password in `.env`).
