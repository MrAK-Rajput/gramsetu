"""Service layer for public scheme browsing, PDF/text chunking & Postgres-to-FAISS sync."""

import hashlib
import re
from uuid import UUID

from fastapi import status

from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.repositories.scheme_repo import SqlAlchemySchemeRepository
from app.schemas.scheme import (
    RagSyncStatusResponse,
    SchemeChunkListResponse,
    SchemeDocumentCreateRequest,
    SchemeDocumentListResponse,
    SchemeDocumentResponse,
    SchemeDocumentVerifyRequest,
)
from app.services.ai_client import AiServiceClient


def _local_fallback_chunks(doc_id: UUID, raw_text: str) -> list[dict[str, object]]:
    cleaned = re.sub(r"\n{3,}", "\n\n", raw_text.replace("\r\n", "\n")).strip()
    if not cleaned:
        return []
    parts = [p.strip() for p in re.split(r"\n{2,}", cleaned) if p.strip()]
    short_id = doc_id.hex[:8]
    chunks: list[dict[str, object]] = []
    for idx, part in enumerate(parts, start=1):
        sha = hashlib.sha256(part.encode("utf-8")).hexdigest()
        chunks.append(
            {
                "chunk_index": idx,
                "passage_ref": f"{short_id}-p{idx}",
                "heading": None,
                "content_text": part[:2000],
                "content_sha256": sha,
            }
        )
    return chunks


class SchemeService:
    """Coordinates verified scheme queries, document chunk extraction & RAG synchronization."""

    def __init__(
        self,
        scheme_repo: SqlAlchemySchemeRepository,
        ai_client: AiServiceClient | None = None,
    ) -> None:
        self._scheme_repo = scheme_repo
        self._ai_client = ai_client

    async def list_public_schemes(
        self,
        *,
        sector: str | None = None,
        language: str | None = None,
    ) -> SchemeDocumentListResponse:
        """Return verified scheme documents visible to residents and guests."""
        return await self._scheme_repo.list_public_schemes(sector=sector, language=language)

    async def get_public_scheme(self, *, scheme_id: UUID) -> SchemeDocumentResponse:
        """Return details for a single verified scheme document."""
        return await self._scheme_repo.get_public_scheme(scheme_id=scheme_id)

    async def list_admin_documents(
        self,
        *,
        status_filter: str | None = None,
        sector: str | None = None,
    ) -> SchemeDocumentListResponse:
        """Return all corpus documents (with chunk counts) for official/verifier review."""
        return await self._scheme_repo.list_admin_documents(
            status_filter=status_filter,
            sector=sector,
        )

    async def create_pending_document(
        self,
        *,
        auth: AuthContext,
        payload: SchemeDocumentCreateRequest,
    ) -> SchemeDocumentResponse:
        """Submit a candidate document + optional PDF/raw text for chunking and review."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Staff account required",
                detail="Authenticated staff user ID is required.",
                error_type="forbidden",
            )
        doc = await self._scheme_repo.create_pending_document(
            tenant_id=auth.tenant_id,
            actor_id=auth.user_id,
            payload=payload,
        )
        if payload.pdf_base64 or payload.raw_text:
            chunk_dicts: list[dict[str, object]] = []
            if self._ai_client is not None:
                extracted = await self._ai_client.extract_document(
                    doc_id=str(doc.id),
                    pdf_base64=payload.pdf_base64,
                    raw_text=payload.raw_text,
                )
                if extracted is not None:
                    chunk_dicts = [
                        {
                            "chunk_index": c.chunk_index,
                            "passage_ref": c.passage_ref,
                            "heading": c.heading,
                            "content_text": c.content_text,
                            "content_sha256": c.content_sha256,
                        }
                        for c in extracted
                    ]
            if not chunk_dicts and payload.raw_text:
                chunk_dicts = _local_fallback_chunks(doc.id, payload.raw_text)
            if chunk_dicts:
                cnt = await self._scheme_repo.replace_document_chunks(
                    doc_id=doc.id,
                    language=doc.language,
                    sector=doc.sector,
                    chunks=chunk_dicts,
                )
                doc = doc.model_copy(update={"chunk_count": cnt})
        return doc

    async def list_document_chunks(self, *, doc_id: UUID) -> SchemeChunkListResponse:
        """Return normalized document chunks stored in PostgreSQL for verifier preview."""
        return await self._scheme_repo.list_document_chunks(doc_id=doc_id)

    async def verify_document(
        self,
        *,
        auth: AuthContext,
        doc_id: UUID,
        payload: SchemeDocumentVerifyRequest,
    ) -> SchemeDocumentResponse:
        """Approve or retire a corpus document and automatically sync verified chunks to RAG."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Verifier account required",
                detail="Authenticated verifier user ID is required.",
                error_type="forbidden",
            )
        updated = await self._scheme_repo.verify_document(
            tenant_id=auth.tenant_id,
            verifier_id=auth.user_id,
            doc_id=doc_id,
            payload=payload,
        )
        await self.sync_rag_index()
        return updated

    async def sync_rag_index(self) -> RagSyncStatusResponse:
        """Push verified `scheme_document_chunk` rows from PostgreSQL to ai-service FAISS+BM25."""
        verified_chunks, skipped = await self._scheme_repo.list_verified_chunks_for_rag()
        if self._ai_client is None or not verified_chunks:
            return RagSyncStatusResponse(
                synced=False,
                indexed_documents=len({c["doc_id"] for c in verified_chunks}),
                skipped_unverified_documents=skipped,
                indexed_chunks=len(verified_chunks),
                embedding_model="none",
            )
        res = await self._ai_client.sync_rag_corpus(
            verified_chunks=verified_chunks,
            skipped_unverified_documents=skipped,
        )
        if res is None:
            return RagSyncStatusResponse(
                synced=False,
                indexed_documents=len({c["doc_id"] for c in verified_chunks}),
                skipped_unverified_documents=skipped,
                indexed_chunks=len(verified_chunks),
                embedding_model="unavailable",
            )
        return RagSyncStatusResponse(
            synced=True,
            indexed_documents=res.indexed_documents,
            skipped_unverified_documents=res.skipped_unverified_documents,
            indexed_chunks=res.indexed_chunks,
            embedding_model=res.embedding_model,
        )
