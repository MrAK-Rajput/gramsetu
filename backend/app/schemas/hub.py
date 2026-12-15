"""Pydantic schemas for Panchayat hub notices, directory, charter, works, and feeds."""

from datetime import UTC, datetime
from typing import Any, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator


class NoticeCreateRequest(BaseModel):
    """Official/admin request to publish a Panchayat notice with optional TTS synthesis."""

    model_config = ConfigDict(extra="forbid")

    category: str = Field(min_length=2, max_length=64)
    title: str = Field(min_length=3, max_length=240)
    body: str = Field(min_length=3, max_length=8000)
    title_en: str | None = Field(default=None, min_length=3, max_length=240)
    title_hi: str | None = Field(default=None, min_length=3, max_length=240)
    body_en: str | None = Field(default=None, min_length=3, max_length=8000)
    body_hi: str | None = Field(default=None, min_length=3, max_length=8000)
    audio_asset_id: UUID | None = None
    publish_at: datetime | None = None
    expires_at: datetime | None = None
    generate_tts: bool = False
    tts_language: str = Field(default="hi", pattern=r"^[a-z]{2,5}$")

    @model_validator(mode="after")
    def _validate_window(self) -> "NoticeCreateRequest":
        effective_publish = self.publish_at or datetime.now(UTC)
        if self.expires_at is not None and self.expires_at <= effective_publish:
            raise ValueError("expires_at must be later than publish_at")
        return self


class NoticeUpdateRequest(BaseModel):
    """Official/admin patch request for an existing Panchayat notice."""

    model_config = ConfigDict(extra="forbid")

    category: str | None = Field(default=None, min_length=2, max_length=64)
    title: str | None = Field(default=None, min_length=3, max_length=240)
    body: str | None = Field(default=None, min_length=3, max_length=8000)
    title_en: str | None = Field(default=None, min_length=3, max_length=240)
    title_hi: str | None = Field(default=None, min_length=3, max_length=240)
    body_en: str | None = Field(default=None, min_length=3, max_length=8000)
    body_hi: str | None = Field(default=None, min_length=3, max_length=8000)
    audio_asset_id: UUID | None = None
    publish_at: datetime | None = None
    expires_at: datetime | None = None
    status: Literal["published", "archived", "expired"] | None = None
    generate_tts: bool = False
    tts_language: str = Field(default="hi", pattern=r"^[a-z]{2,5}$")


class NoticeResponse(BaseModel):
    """Panchayat notice board representation returned to clients."""

    id: UUID
    tenant_id: UUID
    category: str
    title: str
    body: str
    title_en: str | None = None
    title_hi: str | None = None
    body_en: str | None = None
    body_hi: str | None = None
    audio_asset_id: UUID | None = None
    audio_url: str | None = None
    publish_at: datetime
    expires_at: datetime | None = None
    status: str
    tts_status: str = "not_requested"
    created_at: datetime
    updated_at: datetime


class NoticeListResponse(BaseModel):
    """Active non-expired notices for a Gram Panchayat."""

    items: list[NoticeResponse]
    server_time: datetime


class NoticeExpireSweepResponse(BaseModel):
    """Summary of notices archived by expiry sweep."""

    expired_count: int
    expired_ids: list[UUID]
    swept_at: datetime


class DirectoryEntryResponse(BaseModel):
    """Representative or public facility entry in a Gram Panchayat."""

    id: UUID
    tenant_id: UUID
    name: str
    role_type: str
    contact: str
    latitude: float | None = None
    longitude: float | None = None
    updated_at: datetime


class DirectoryListResponse(BaseModel):
    """Tenant directory listing."""

    items: list[DirectoryEntryResponse]
    server_time: datetime


class PublicWorkResponse(BaseModel):
    """Gram Panchayat public work status entry."""

    id: UUID
    tenant_id: UUID
    title: str
    status: str
    budget_text: str
    latitude: float | None = None
    longitude: float | None = None
    updated_at: datetime


class PublicWorkListResponse(BaseModel):
    """Tenant public works listing."""

    items: list[PublicWorkResponse]
    server_time: datetime


class CharterServiceItem(BaseModel):
    """One citizen charter service commitment and SLA."""

    service_name: str
    department: str
    sla_days: int
    fee_text: str
    required_docs: list[str]


class CharterResponse(BaseModel):
    """Gram Panchayat citizen charter service commitments."""

    tenant_id: UUID
    services: list[CharterServiceItem]
    fetched_at: datetime
    from_cache: bool


FeedSourceType = Literal["weather", "mandi", "portal"]


class FeedCacheResponse(BaseModel):
    """Cached public feed card response (weather, mandi, portal)."""

    tenant_id: UUID
    source_type: FeedSourceType
    payload: dict[str, Any]
    fetched_at: datetime
    expires_at: datetime | None = None
    stale: bool
    from_cache: bool


def _default_feed_sources() -> list[FeedSourceType]:
    return ["weather", "mandi", "portal"]


class AdminFeedRefreshRequest(BaseModel):
    """Official/admin request to refresh public feed adapters for their tenant."""

    model_config = ConfigDict(extra="forbid")

    source_types: list[FeedSourceType] = Field(
        default_factory=_default_feed_sources,
        min_length=1,
    )
