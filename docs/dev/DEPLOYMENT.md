# GramSetu Free-Cloud Demo Deployment

This guide deploys the current backend, AI service, admin console, database, and media storage using free tiers:

- **Render Free:** backend API, AI API, and Next.js admin console.
- **Supabase Free:** PostgreSQL with PostGIS and pgvector, plus private S3-compatible media storage.
- **Google Gemini API:** optional speech, embedding, and grounded-answer provider; local fallback remains available.

The generated Render and Supabase URLs are stable until a service/project is deleted or renamed. Free services can sleep, pause, restart, or hit quotas; this is a **synthetic-data demo path, not production hosting**. Do not enter real resident data, photos, audio, phone numbers, grievance details, or exact locations.

## 1. Free-tier limits and decision gates

Review current provider terms before creating resources:

- [Render free instance limits](https://render.com/docs/free): free web services sleep after 15 minutes without inbound traffic, take about a minute to wake, use ephemeral filesystems, and share workspace-level monthly instance-hour/bandwidth/build limits. Free instances are not recommended for production. The free plan has 0.1 CPU and 512 MB RAM. Render may suspend a free service for unusually high outbound traffic, including database, API, or storage calls.
- [Supabase Free plan and billing](https://supabase.com/docs/guides/platform/billing-on-supabase) / [pricing](https://supabase.com/pricing): current published limits include 500 MB database size, 1 GB file storage, and project pausing after a week of inactivity. Stay on Free. If signup or service activation asks you to add a payment method, stop rather than upgrade; use the local Docker + tunnel demo instead.
- Supabase Free has no production backup/SLA guarantees. Export only synthetic demo data if you need to preserve it.

The API and AI services can sleep independently. Before a live demo, open each service's health URL once and allow the cold start to finish. Do not try to keep them awake with artificial polling.

## 2. Prepare accounts and project values

1. Push the reviewed project branch to GitHub. Connect Render to the repository. Do not deploy a branch containing unreviewed changes or secrets.
2. Create one Supabase project on its Free plan. Choose a region near the Render region and keep the project; deleting it changes the database/storage URLs.
3. In a private password manager, record the Supabase database password, pooler connection details, project S3 endpoint, S3 region, access key, and secret key.
4. Generate a random backend JWT secret and a separate random backend-to-AI key. For example, from a local Python terminal:
   ```powershell
   python -c "import secrets; print(secrets.token_hex(32))"
   ```
   Run it twice. Never put either value in source control, Android config, a `NEXT_PUBLIC_*` variable, or a chat message.
5. Obtain a Gemini API key only if the demo needs online speech/RAG features. Never put it in the web-admin or Android build.

## 3. Prepare the Supabase database

### Enable the required extensions

In Supabase **Database → Extensions**, enable `postgis` and `vector` in the `extensions` schema before the first backend deployment. Supabase recommends keeping PostGIS out of `public`; the backend migrations already use `CREATE EXTENSION IF NOT EXISTS`, so pre-enabling the extensions makes those migration statements no-ops.

The application uses unqualified PostGIS and vector type/function names. In **SQL Editor**, run this as the project database administrator:

```sql
ALTER ROLE postgres SET search_path = "$user", public, extensions;
```

Reconnect after changing the role setting. Verify the extension schema and resolution in a new SQL session:

```sql
SELECT extname, extnamespace::regnamespace
FROM pg_extension
WHERE extname IN ('postgis', 'vector');

SHOW search_path;
SELECT postgis_full_version(), '[1,2]'::vector;
```

Both extensions should resolve from `extensions` in the search path. If your project shows them in `public`, or the final query fails, stop and correct the Supabase extension setup before deploying. Do not change or manually edit the repository migrations for this demo.

### Copy a safe connection string

In Supabase **Connect**, choose **Session pooler**, not Transaction pooler. Render uses an IPv4 network and the application uses SQLAlchemy/asyncpg sessions and prepared statements. Copy the host and username exactly from the dashboard. Set the Render backend variable in this form:

```text
postgresql+asyncpg://<SESSION_POOLER_USERNAME>:<URL_ENCODED_PASSWORD>@<SESSION_POOLER_HOST>:5432/postgres?ssl=require
```

Replace the placeholders with dashboard values. Percent-encode reserved characters in the password. Use port `5432`; do not use the transaction pooler's port `6543`. Do not put this URL in a client app or public build variable.

### Create private media storage

In Supabase **Storage**, create a **private** bucket named `gramsetu-media`. In **Storage → S3 Connection**, enable the S3 protocol and copy the endpoint, region, access key, and secret key. The endpoint includes the `/storage/v1/s3` path; use the dashboard value rather than removing or inventing a path.

The backend returns short-lived, signed PUT/GET URLs to Android clients. Set both `OBJECT_STORAGE_ENDPOINT` and `OBJECT_STORAGE_PUBLIC_URL` to the exact S3 endpoint from Supabase. Keep the bucket private and keep S3 credentials server-side; Supabase S3 keys can bypass bucket RLS.

## 4. Deploy the backend API on Render

Create a **Web Service** from the connected repository:

| Render setting | Value |
|---|---|
| Name | `gramsetu-api` (keep this name to keep the app URL stable) |
| Region | Same region as the AI service |
| Branch | Reviewed deployment branch |
| Runtime | Docker |
| Root directory / Docker context | Repository root |
| Dockerfile path | `backend/Dockerfile` |
| Health check path | `/v1/readyz` |
| Instance | Free |

Set the following environment variables in Render's service settings. Secret values must be entered as secret environment variables.

| Variable | Value |
|---|---|
| `APP_ENV` | `production` |
| `DATABASE_URL` | Supabase Session-pooler URL above |
| `JWT_SECRET` | Random value, at least 32 characters |
| `AI_SERVICE_API_KEY` | Random value, at least 16 characters; same value on the AI service |
| `AI_SERVICE_URL` | `https://<your-ai-service>.onrender.com` |
| `CORS_ORIGINS` | `https://<your-admin-service>.onrender.com` |
| `OBJECT_STORAGE_ENDPOINT` | Supabase S3 endpoint, including `/storage/v1/s3` |
| `OBJECT_STORAGE_PUBLIC_URL` | Same exact Supabase S3 endpoint |
| `OBJECT_STORAGE_REGION` | Supabase S3 region from its dashboard |
| `OBJECT_STORAGE_BUCKET` | `gramsetu-media` |
| `OBJECT_STORAGE_ACCESS_KEY` | Supabase S3 access key |
| `OBJECT_STORAGE_SECRET_KEY` | Supabase S3 secret key (at least 16 characters) |
| `ENABLE_BACKGROUND_WORKERS` | `true` |
| `BACKGROUND_WORKER_INTERVAL_SECONDS` | `30` |
| `FEED_REFRESH_INTERVAL_SECONDS` | `3600` |

Use Render's **Docker Command** to bind to Render's injected port, run migrations, and run exactly one API worker (the in-process maintenance loop must not be duplicated):

```sh
/bin/sh -c 'uv run --no-sync alembic upgrade head && uv run --no-sync uvicorn app.main:app --host 0.0.0.0 --port "${PORT:-10000}" --workers 1'
```

The migration runs before the API starts. Render may restart/sleep the process; migrations are revision-based and safe to re-run. Check the deploy logs for migration completion and a healthy `/v1/readyz` before continuing.

Record the service URL, for example `https://gramsetu-api.onrender.com`. Do not rename the service after building an Android APK that points to it.

## 5. Deploy the AI service on Render

Create a second **Web Service** from the same repo:

| Render setting | Value |
|---|---|
| Name | `gramsetu-ai` |
| Region | Same region as the backend |
| Runtime | Docker |
| Root directory / Docker context | Repository root |
| Dockerfile path | `ai-service/Dockerfile` |
| Health check path | `/v1/readyz` |
| Instance | Free |

Set:

| Variable | Value |
|---|---|
| `APP_ENV` | `production` |
| `AI_SERVICE_API_KEY` | The same secret configured on the backend |
| `LLM_API_KEY` | Gemini API key, or leave empty to use local fallback behavior |
| `LLM_PROVIDER` | `gemini` when a Gemini key is set; otherwise `extractive_fallback` |
| `SPEECH_PROVIDER` | `gemini` when a Gemini key is set; otherwise `local_fallback` |

Set the Docker Command:

```sh
uv run --no-sync uvicorn app.main:app --host 0.0.0.0 --port "${PORT:-10000}"
```

The AI service is a public Render web service on the Free plan. Its inference endpoints require `X-API-Key`; only the backend should receive that key. The health endpoints are intentionally public. Confirm `/v1/readyz` returns `200` and that the deployment logs do not show memory exhaustion.

The service rebuilds its FAISS index from the verified corpus bundled in the container when it starts. Render's filesystem is ephemeral, so admin-triggered RAG indexing is not durable across restarts/redeploys. Re-verify and re-index documents after a restart; the default packaged demo corpus is the stable source.

## 6. Deploy the web-admin console on Render

Create a third **Web Service**:

| Render setting | Value |
|---|---|
| Name | `gramsetu-admin` |
| Runtime | Node |
| Root directory | `web-admin` |
| Build command | `corepack enable && corepack prepare pnpm@9.15.4 --activate && corepack pnpm install --frozen-lockfile && corepack pnpm build` |
| Start command | `corepack pnpm start -- --hostname 0.0.0.0 --port $PORT` |
| Instance | Free |

Set this environment variable **before the first build**:

```text
NEXT_PUBLIC_API_BASE_URL=https://<your-api-service>.onrender.com
```

`NEXT_PUBLIC_API_BASE_URL` is compiled into browser JavaScript by Next.js. If the API URL changes, update the variable and redeploy the admin console. Copy the final admin URL into the API's `CORS_ORIGINS` value and redeploy the API.

## 7. Bootstrap one synthetic demo Panchayat

The API Docker image runs Alembic migrations during startup. Bootstrap the demo tenant and staff from a trusted local machine after `/v1/readyz` succeeds; do not use the development seed loader on the hosted database.

1. Create a local ignored file named `.env.deploy` in the repository root. Start from `.env.example`, set `APP_ENV=production`, and fill in the same `DATABASE_URL`, `JWT_SECRET`, `AI_SERVICE_API_KEY`, and `OBJECT_STORAGE_SECRET_KEY` values used in Render. Set these synthetic demo values too:
   ```dotenv
   PILOT_GP_NAME=GramSetu Demo Panchayat
   PILOT_GP_DISTRICT=Demo District
   PILOT_GP_STATE=Demo State
   PILOT_GP_LATITUDE=26.0
   PILOT_GP_LONGITUDE=80.0
   PILOT_ADMIN_USERNAME=demo_admin
   PILOT_ADMIN_INITIAL_PIN=<your-new-six-digit-demo-pin>
   PILOT_VERIFIER_USERNAME=demo_verifier
   PILOT_VERIFIER_INITIAL_PIN=<a-different-six-digit-pin>
   PILOT_OFFICIAL_USERNAME=demo_official
   PILOT_OFFICIAL_INITIAL_PIN=<a-different-six-digit-pin>
   PILOT_FIELD_WORKER_USERNAME=demo_field
   PILOT_FIELD_WORKER_INITIAL_PIN=<a-different-six-digit-pin>
   ```
   `.env.deploy` is ignored by Git. Never commit, upload, or share it.
2. Install backend dependencies and run the idempotent bootstrap:
   ```powershell
   Set-Location backend
   uv sync --locked
   uv run --env-file ..\.env.deploy --no-sync python -m scripts.bootstrap_prod
   ```
3. Save the returned tenant ID in your private notes. Test the demo staff PINs, then replace any initial demo credentials before wider sharing. Do not use the script's built-in default PINs.
4. Remove `.env.deploy` when setup is complete, or keep it only in an encrypted local secret store. It contains privileged database and storage credentials.

## 8. Connect the Android app to the stable API URL

Build the release APK with the API URL including a trailing slash:

```powershell
Set-Location android
.\gradlew.bat assembleRelease checkReleaseApkSize "-PGRAMSETU_API_BASE_URL=https://<your-api-service>.onrender.com/" --no-daemon
```

The release build already rejects non-HTTPS API URLs. Keep the Android signing keystore and passwords outside the repository. Do not place database, storage, Gemini, or AI-service secrets in Android build properties; the APK needs only the public API URL.

## 9. Deploy and smoke-test checklist

### Before deployment: local quality checks

Run these checks before adding hosted service credentials to your shell. Backend integration tests use real PostgreSQL and truncate test tables. They now reject non-local database hosts by default; keep tests isolated from the Supabase URL.

```powershell
Set-Location backend
uv sync --locked
uv run ruff check .
uv run mypy .
uv run pytest -v

Set-Location ..\ai-service
uv sync --locked
uv run ruff check .
uv run mypy .
uv run pytest -v
uv run python -m app.eval.run_eval

Set-Location ..\web-admin
corepack pnpm install --frozen-lockfile
corepack pnpm lint
corepack pnpm test
corepack pnpm build

Set-Location ..
docker compose --env-file .env.example -f infra/docker-compose.prod.yml config --quiet
```

Use `--quiet`: the production Compose file imports the ignored local `.env`, and a normal `compose config` prints the fully merged environment values.

The backend tests require the local PostGIS/pgvector database from `infra/docker-compose.yml`. If your machine has a deployment `DATABASE_URL` environment variable set, use `TEST_DATABASE_URL` for the local test database or clear the deployment variable before running tests. Never point `uv run pytest` at a hosted or production database.

### After deployment: HTTP and user-flow smoke tests

Replace the URLs with the service URLs from Render. These PowerShell checks must return HTTP 200:

```powershell
Invoke-WebRequest https://<your-api-service>.onrender.com/v1/healthz
Invoke-WebRequest https://<your-api-service>.onrender.com/v1/readyz
Invoke-WebRequest https://<your-ai-service>.onrender.com/v1/healthz
Invoke-WebRequest https://<your-ai-service>.onrender.com/v1/readyz
Invoke-WebRequest https://<your-admin-service>.onrender.com/
```

Then verify with only synthetic accounts/data:

- Sign into the admin console; confirm metrics and grievance/notice screens load without CORS errors.
- Register a synthetic resident, create and track one grievance, and verify an admin can see and update it.
- Upload one small test image/audio item from Android; confirm the direct signed upload succeeds and the backend can read it.
- Test one assistant request with a valid AI key and one query that should refuse/escalate. No source must never produce an uncited answer.
- Put Android in airplane mode, draft a grievance, reconnect, and confirm the outbox syncs once without a duplicate.
- Wait past the idle window, then repeat the health requests. A stable URL may take about a minute to wake; this is expected on Render Free.
- Confirm Supabase usage remains under its free storage, database, and egress quotas.

Do not run the backend test suite against the deployed URL. It is intentionally guarded because tests migrate and truncate tables. Use HTTP smoke tests for the hosted instance.

## 10. Troubleshooting and rollback

| Symptom | Check |
|---|---|
| Backend fails before binding | Render logs: secret validation, Supabase connection string, extension/search path setup, and Alembic output |
| `/v1/readyz` is 503 | Confirm the Supabase project is active, `DATABASE_URL` uses Session pooler on port 5432, and TLS is enabled |
| Browser reports CORS | `CORS_ORIGINS` must exactly equal the HTTPS admin origin, without a trailing slash |
| Media upload gets 403/SignatureDoesNotMatch | Check S3 endpoint includes `/storage/v1/s3`, region is copied from Supabase, bucket is private and spelled exactly, and `Content-Type` is sent unchanged |
| AI request times out after idle | Warm the AI `/v1/healthz` endpoint before the demo; check the 512 MB service logs and Gemini quota |
| Search/RAG answers differ after restart | The free container has no persistent disk; the corpus index rebuilds at startup. Verify only trusted source documents. |

For code rollback, use Render's previous successful deploy. Supabase Free does not provide production-grade backup/rollback guarantees; keep only synthetic data and recreate a disposable demo project if its schema/data becomes inconsistent. Do not roll back an API image across a database migration without reviewing migration compatibility.

## 11. Alternative: local full-stack demo

If free providers pause, require a payment method, or exceed their free limits, use the existing full-stack Compose setup and tunnel instructions in [infra/README.md](../../infra/README.md). A local tunnel is free but the host computer must remain online; a quick-tunnel URL is not a permanent Android API URL.

## Provider documentation checked

- [Render Docker deploys](https://render.com/docs/docker) and [web services](https://render.com/docs/web-services)
- [Render Free limitations](https://render.com/docs/free)
- [Supabase database connection modes](https://supabase.com/docs/guides/database/connecting-to-postgres)
- [Supabase PostGIS](https://supabase.com/docs/guides/database/extensions/postgis) and [pgvector](https://supabase.com/docs/guides/database/extensions/pgvector)
- [Supabase S3 compatibility](https://supabase.com/docs/guides/storage/s3/compatibility) and [S3 authentication](https://supabase.com/docs/guides/storage/s3/authentication)
- [Supabase billing and Free plan](https://supabase.com/docs/guides/platform/billing-on-supabase)
