"""Pydantic schemas for public scheme documents and RAG corpus verification workflow."""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator


class SchemeDocumentCreateRequest(BaseModel):
    """Official/verifier request to register a candidate official scheme document."""

    model_config = ConfigDict(extra="forbid")

    title: str = Field(min_length=3, max_length=240)
    source_url: str = Field(min_length=10, max_length=512)
    publisher: str = Field(min_length=2, max_length=160)
    published_at: datetime | None = None
    language: str = Field(default="en", pattern=r"^[a-z]{2,5}$")
    sector: str = Field(min_length=2, max_length=64)
    raw_text: str | None = Field(default=None, max_length=300_000)
    pdf_base64: str | None = Field(default=None, max_length=25_000_000)

    @field_validator("source_url")
    @classmethod
    def _validate_http_url(cls, value: str) -> str:
        trimmed = value.strip()
        if not (trimmed.startswith("https://") or trimmed.startswith("http://")):
            raise ValueError("source_url must start with https:// or http://")
        return trimmed


class SchemeDocumentVerifyRequest(BaseModel):
    """Verifier/admin decision approving or retiring a scheme corpus document."""

    model_config = ConfigDict(extra="forbid")

    decision: Literal["verified", "retired"]
    note: str | None = Field(default=None, max_length=500)


class SchemeDocumentResponse(BaseModel):
    """Public or admin metadata view of a scheme corpus source."""

    id: UUID
    title: str
    source_url: str
    publisher: str
    published_at: datetime | None = None
    verified_at: datetime | None = None
    verified_by: UUID | None = None
    language: str
    sector: str
    status: str
    chunk_count: int = 0
    updated_at: datetime


class SchemeChunkPreviewItem(BaseModel):
    """Verified or pending extracted chunk text stored in PostgreSQL."""

    chunk_index: int
    passage_ref: str
    heading: str | None = None
    content_text: str
    content_sha256: str


class SchemeChunkListResponse(BaseModel):
    """List of normalized document chunks for a corpus document."""

    doc_id: UUID
    items: list[SchemeChunkPreviewItem]


class RagSyncStatusResponse(BaseModel):
    """Status returned after syncing verified Postgres chunks to ai-service."""

    synced: bool
    indexed_documents: int
    skipped_unverified_documents: int
    indexed_chunks: int
    embedding_model: str


class SchemeDocumentListResponse(BaseModel):
    """List wrapper for scheme corpus documents."""

    items: list[SchemeDocumentResponse]
    server_time: datetime
