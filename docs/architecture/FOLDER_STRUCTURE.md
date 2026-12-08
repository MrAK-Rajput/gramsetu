# Folder Structure (target)

```
gramsetu/
├── AGENTS.md  GEMINI.md  README.md  CONTRIBUTING.md  SECURITY.md  CHANGELOG.md  LICENSE
├── .agents/            rules/ workflows/ skills/
├── .github/            CI, PR/issue templates, CODEOWNERS
├── android/            Kotlin app (app/, core/, feature-*/ modules to be decided by ADR)
├── backend/            FastAPI (app/{api,auth,core,models,repositories,services}, migrations/, tests/)
├── ai-service/         FastAPI (app/{asr_tts,rag,classifier,pii}, tests/)
├── web-admin/          Next.js app
├── infra/              docker-compose, Dockerfiles, scripts
├── data/               rag-corpus/ golden-sets/ seed/
└── docs/               product architecture design dev git testing audit ops agent research
```
Scaffold each module only when its task begins; do not create empty frameworks ahead of time. Update this file when structure changes.
