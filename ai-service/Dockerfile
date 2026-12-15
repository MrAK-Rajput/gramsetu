FROM python:3.12-slim

COPY --from=ghcr.io/astral-sh/uv:0.6.14 /uv /usr/local/bin/uv

WORKDIR /app

COPY ai-service/pyproject.toml ai-service/uv.lock ./
RUN uv sync --frozen --no-dev --no-install-project

COPY ai-service/app ./app
COPY data /data

ENV FAISS_INDEX_PATH=/data/faiss_index \
    RAG_CORPUS_PATH=/data/rag-corpus \
    CLASSIFIER_TRAIN_PATH=/data/classifier/complaints_train.jsonl

EXPOSE 8001

CMD ["uv", "run", "--no-sync", "uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8001"]
