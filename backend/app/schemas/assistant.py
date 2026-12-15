"""Schemas for voice transcription and grounded RAG assistant endpoints."""

import base64

from pydantic import BaseModel, ConfigDict, Field, field_validator


class AssistantTranscribeRequest(BaseModel):
    """2 GB device fallback audio payload forwarded to ai-service speech adapter."""

    model_config = ConfigDict(extra="forbid")

    audio_base64: str = Field(min_length=4, max_length=7_000_000)
    language: str = Field(default="hi", min_length=2, max_length=10)
    mime: str = Field(default="audio/wav", min_length=3, max_length=64)

    @field_validator("audio_base64")
    @classmethod
    def _validate_base64(cls, value: str) -> str:
        try:
            raw = base64.b64decode(value, validate=True)
        except ValueError as exc:
            raise ValueError("audio_base64 must be valid base64") from exc
        if not raw:
            raise ValueError("audio_base64 cannot decode to empty bytes")
        return value


class AssistantTranscribeResponse(BaseModel):
    """Transcription result returned to authenticated residents/Sahayaks."""

    text: str
    language: str
    confidence: float
    provider: str


class AssistantQueryRequest(BaseModel):
    """Grounded civic scheme / Water & Sanitation question from resident or guest."""

    model_config = ConfigDict(extra="forbid")

    query: str = Field(min_length=2, max_length=2000)
    language: str = Field(default="hi", min_length=2, max_length=10)
    top_k: int = Field(default=3, ge=1, le=8)


class AssistantCitationResponse(BaseModel):
    """Source metadata attached to every non-refusal assistant response."""

    doc_id: str
    title: str
    url: str
    published_at: str | None = None
    verified_at: str
    passage_ref: str


class AssistantEscalationResponse(BaseModel):
    """Escalation details shown whenever answer cannot be grounded safely."""

    needed: bool
    reason: str | None = None
    contact: str | None = None


class AssistantQueryResponse(BaseModel):
    """RAG assistant response shape aligned with API_SPEC.md."""

    answer: str | None
    language: str
    citations: list[AssistantCitationResponse]
    confidence: float
    escalation: AssistantEscalationResponse
