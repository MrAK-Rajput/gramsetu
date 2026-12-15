# GramSetu Deployment Guide (College Demo & Production)

Use `infra/docker-compose.prod.yml` + Caddy single-origin routing (`/v1/*` -> `backend`, `/<bucket>/*` -> `minio`, `/*` -> `web-admin`). Because `web-admin` builds with `NEXT_PUBLIC_API_BASE_URL=/` (same-origin relative `/v1/*` calls), one HTTPS origin serves the entire stack without CORS issues or rebuilds per tunnel URL.

## 1. Required `.env` Settings Outside Development
Set in root `.env` (never commit):
- `APP_ENV=production`
- `JWT_SECRET=<64-hex random secret>` (`>= 32` chars; no `change-me` or `$`)
- `POSTGRES_PASSWORD`, `OBJECT_STORAGE_ACCESS_KEY`, `OBJECT_STORAGE_SECRET_KEY` (`>= 16` chars), `AI_SERVICE_API_KEY` (`>= 16` chars)
- `LLM_API_KEY=<Google Gemini API key>`
- `IMD_WEATHER_FEED_URL=https://api.open-meteo.com/v1/forecast`
- `AGMARKNET_MANDI_FEED_URL=https://api.data.gov.in/resource/9ef84268-d588-465a-a308-a864a43d0070`
- `AGMARKNET_API_KEY=<data.gov.in API key>`
- Public origin URLs (see Section 2 or 3 below):
  - `CORS_ORIGINS=https://<YOUR_PUBLIC_HOST>`
  - `OBJECT_STORAGE_PUBLIC_URL=https://<YOUR_PUBLIC_HOST>`

## 2. College Live Demo Setup (Zero Domain / Zero Port-Forwarding)
1. Start the full stack locally with Docker Desktop running:
   ```powershell
   docker compose --env-file .env -f infra/docker-compose.prod.yml up -d --build
   ```
2. Start a free HTTPS quick tunnel pointing at Caddy `:80`:
   ```powershell
   cloudflared tunnel --url http://localhost:80
   ```
   Copy the emitted `https://<random>.trycloudflare.com` URL.
3. Update `.env` `CORS_ORIGINS` and `OBJECT_STORAGE_PUBLIC_URL` to `https://<random>.trycloudflare.com`, then recreate `backend` and `backend-worker`:
   ```powershell
   docker compose --env-file .env -f infra/docker-compose.prod.yml up -d backend backend-worker
   ```
4. Bootstrap a tenant + staff PINs (or load full demo GPs via `scripts.seed_dev`):
   ```powershell
   docker compose --env-file .env -f infra/docker-compose.prod.yml exec backend uv run --no-sync python -m scripts.bootstrap_prod
   ```
   And optionally build Gemini RAG embeddings (`corpus.faiss`) if you switched from local embeddings:
   ```powershell
   docker compose --env-file .env -f infra/docker-compose.prod.yml exec ai-service uv run --no-sync python -m app.rag.ingest
   ```
5. Build the release Android APK pointing to that HTTPS URL:
   ```powershell
   cd android
   .\gradlew.bat assembleRelease checkReleaseApkSize -PGRAMSETU_API_BASE_URL=https://<random>.trycloudflare.com/ --no-daemon
   ```

## 3. Custom Domain / VPS Production Setup
1. Point DNS `A` record for `<YOUR_DOMAIN>` to your VPS public IP (ports `80` and `443` open).
2. Set `CADDY_SITE_ADDRESS=<YOUR_DOMAIN>`, `CORS_ORIGINS=https://<YOUR_DOMAIN>`, and `OBJECT_STORAGE_PUBLIC_URL=https://<YOUR_DOMAIN>` in `.env`.
3. Run:
   ```bash
   docker compose --env-file .env -f infra/docker-compose.prod.yml up -d --build
   docker compose --env-file .env -f infra/docker-compose.prod.yml exec backend uv run --no-sync python -m scripts.bootstrap_prod
   ```
Caddy automatically provisions and renews Let's Encrypt TLS certificates for `<YOUR_DOMAIN>`.
