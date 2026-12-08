# Deployment
Status: planned. Containers: backend, ai-service, web-admin, Postgres/PostGIS, MinIO (S3-compatible). TLS termination via reverse proxy. Config via env vars/secrets (never in repo). Database migrations run as an explicit, reviewed step. Android distributed as signed APK/AAB (keystore kept outside the repo).
## Release log
| Version | Date | Environment | Notes |
|---|---|---|---|
