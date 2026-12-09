"""Curated FAISS RAG ingestion and grounded query endpoints."""

from typing import Annotated

from fastapi import APIRouter, Depends, Request

from app.core.security import verify_internal_api_key
from app.rag.retriever import RagRetrieverService
from app.schemas.ai import (
    RagIngestRequest,
    RagIngestResponse,
    RagQueryRequest,
    RagQueryResponse,
)

router = APIRouter(prefix="/rag", tags=["rag"])


def get_rag_service(request: Request) -> RagRetrieverService:
    """Resolve RagRetrieverService on FastAPI app state."""
    return request.app.state.rag_service  # type: ignore[no-any-return]


@router.post("/ingest", response_model=RagIngestResponse)
async def ingest_rag_corpus(
    payload: RagIngestRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    service: Annotated[RagRetrieverService, Depends(get_rag_service)],
) -> RagIngestResponse:
    """Rebuild FAISS IndexFlatIP strictly from verified corpus documents."""
    store = await service.ingest(corpus_dir=payload.corpus_dir, persist=True)
    return RagIngestResponse(
        indexed_documents=store.indexed_documents,
        skipped_unverified_documents=store.skipped_unverified_documents,
        indexed_chunks=len(store.chunks),
        embedding_model=store.embedding_model,
        index_path=store.index_path,
    )


@router.post("/query", response_model=RagQueryResponse)
async def query_rag_assistant(
    payload: RagQueryRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    service: Annotated[RagRetrieverService, Depends(get_rag_service)],
) -> RagQueryResponse:
    """Answer citizen questions strictly from verified corpus with citations or escalate."""
    return await service.query(
        query=payload.query,
        language=payload.language,
        top_k=payload.top_k,
    )
