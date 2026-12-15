"""Curated FAISS+BM25 RAG ingestion, PDF extraction, and grounded query endpoints."""

import base64
from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Request, status

from app.core.security import verify_internal_api_key
from app.rag.chunker import chunk_document_text, extract_text_from_pdf_bytes
from app.rag.ingest import IndexedChunk
from app.rag.retriever import RagRetrieverService
from app.schemas.ai import (
    RagExtractChunkItem,
    RagExtractRequest,
    RagExtractResponse,
    RagIngestRequest,
    RagIngestResponse,
    RagQueryRequest,
    RagQueryResponse,
)

router = APIRouter(prefix="/rag", tags=["rag"])


def get_rag_service(request: Request) -> RagRetrieverService:
    """Resolve RagRetrieverService on FastAPI app state."""
    return request.app.state.rag_service  # type: ignore[no-any-return]


@router.post("/extract-document", response_model=RagExtractResponse)
async def extract_rag_document(
    payload: RagExtractRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
) -> RagExtractResponse:
    """Extract PDF bytes (via PyMuPDF) or normalize text and split into overlapping chunks."""
    if payload.pdf_base64:
        try:
            pdf_bytes = base64.b64decode(payload.pdf_base64, validate=True)
            extracted = extract_text_from_pdf_bytes(pdf_bytes)
        except Exception as exc:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                detail=f"Invalid PDF content: {exc}",
            ) from exc
    elif payload.raw_text:
        extracted = payload.raw_text
    else:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            detail="Provide either pdf_base64 or raw_text.",
        )

    chunks = chunk_document_text(
        doc_id=payload.doc_id,
        raw_text=extracted,
        max_chars=payload.max_chars,
        overlap_chars=payload.overlap_chars,
    )
    return RagExtractResponse(
        doc_id=payload.doc_id,
        extracted_chars=len(extracted),
        chunks=[
            RagExtractChunkItem(
                chunk_index=c.chunk_index,
                passage_ref=c.passage_ref,
                heading=c.heading,
                content_text=c.content_text,
                content_sha256=c.content_sha256,
            )
            for c in chunks
        ],
    )


@router.post("/ingest", response_model=RagIngestResponse)
async def ingest_rag_corpus(
    payload: RagIngestRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    service: Annotated[RagRetrieverService, Depends(get_rag_service)],
) -> RagIngestResponse:
    """Rebuild FAISS+BM25 index strictly from verified Postgres chunks or local JSON corpus."""
    verified_chunks: list[IndexedChunk] | None = None
    if payload.verified_chunks is not None:
        verified_chunks = [
            IndexedChunk(
                doc_id=item.doc_id,
                title=item.title,
                url=item.url,
                published_at=item.published_at,
                verified_at=item.verified_at,
                verified_by=item.verified_by,
                language=item.language,
                sector=item.sector,
                passage_ref=item.passage_ref,
                text=item.text,
            )
            for item in payload.verified_chunks
        ]

    store = await service.ingest(
        corpus_dir=payload.corpus_dir,
        verified_chunks=verified_chunks,
        skipped_unverified_documents=payload.skipped_unverified_documents,
        persist=True,
    )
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
