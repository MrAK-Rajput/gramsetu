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
    updated_at: datetime


class SchemeDocumentListResponse(BaseModel):
    """List wrapper for scheme corpus documents."""

    items: list[SchemeDocumentResponse]
    server_time: datetime
