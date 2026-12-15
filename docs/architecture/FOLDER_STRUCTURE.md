# Folder Structure (target)

```
gramsetu/
├── AGENTS.md  GEMINI.md  README.md  CONTRIBUTING.md  SECURITY.md  CHANGELOG.md  LICENSE
├── .agents/            rules/ workflows/ skills/
├── .github/            CI, PR/issue templates, CODEOWNERS
├── android/            Kotlin/Compose app (app/, core/{ai,domain,ui,data}/, feature/{assistant,field,onboarding,hub,grievance}/ per ADR-0009)
├── backend/            FastAPI (pyproject.toml, uv.lock, alembic.ini, app/{api,auth,core,models,repositories,services}, migrations/, tests/)
├── ai-service/         FastAPI (pyproject.toml, uv.lock, app/{api,asr_tts,classifier,core,embeddings,eval,pii,rag,schemas}/, tests/)
├── web-admin/          Next.js app (package.json, pnpm-lock.yaml, src/{app,components,lib,test}/)
├── infra/              docker-compose.yml, postgres/ (PostGIS+pgvector Dockerfile & init.sql)
├── data/               rag-corpus/ golden-sets/ seed/
└── docs/               product architecture design dev git testing audit ops agent research
```
Scaffold each module only when its task begins; do not create empty frameworks ahead of time. Update this file when structure changes.
