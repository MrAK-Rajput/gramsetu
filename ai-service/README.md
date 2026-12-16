# AI Service
Isolated FastAPI inference service for Gemini speech/ASR/TTS/translation, verified-document RAG, grievance classification, embeddings, and PII scrubbing.

## Local commands
```bash
cd ai-service
uv sync --locked
uv run fastapi dev --port 8001
uv run ruff check . && uv run mypy . && uv run pytest -v
uv run python -m app.eval.run_eval
```

Use CPython 3.12 and uv 0.12.5 as pinned in `.python-version` and the [toolchain matrix](../docs/dev/TOOLCHAIN_MATRIX.md).

The service falls back to local classification, embeddings, speech, and extractive answers when external providers are unavailable; AI remains optional to core civic workflows. For Render Free deployment, runtime variables, cold-start behavior, and health checks, see [Deployment Guide](../docs/dev/DEPLOYMENT.md).
