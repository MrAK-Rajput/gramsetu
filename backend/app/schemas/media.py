"""Pydantic schemas for presigned media upload URLs."""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

ALLOWED_IMAGE_MIMES: frozenset[str] = frozenset({"image/jpeg", "image/webp"})
ALLOWED_AUDIO_MIMES: frozenset[str] = frozenset(
    {"audio/aac", "audio/mp4", "audio/ogg", "audio/mpeg", "audio/wav"}
)
ALLOWED_MEDIA_MIMES: frozenset[str] = ALLOWED_IMAGE_MIMES | ALLOWED_AUDIO_MIMES

MIME_EXTENSION_MAP: dict[str, str] = {
    "image/jpeg": "jpg",
    "image/webp": "webp",
    "audio/aac": "aac",
    "audio/mp4": "m4a",
    "audio/ogg": "ogg",
    "audio/mpeg": "mp3",
    "audio/wav": "wav",
}


class MediaUploadUrlRequest(BaseModel):
    """Client request for a presigned S3/MinIO PUT upload URL."""

    model_config = ConfigDict(extra="forbid")

    client_uuid: UUID | None = None
    mime: str = Field(min_length=3, max_length=128)
    size_bytes: int = Field(gt=0)
    checksum: str = Field(min_length=64, max_length=128, pattern=r"^[0-9a-fA-F]+$")


class MediaUploadUrlResponse(BaseModel):
    """Presigned PUT target and persisted media_asset metadata."""

    media_asset_id: UUID
    object_key: str
    upload_url: str
    method: Literal["PUT"] = "PUT"
    headers: dict[str, str]
    expires_in_seconds: int


class MediaCleanupResponse(BaseModel):
    """Summary of expired unreferenced MediaAsset rows removed from DB and MinIO."""

    deleted_count: int
    deleted_ids: list[UUID]
    ttl_hours: int
    checked_before: datetime
