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
