"""Schemas for idempotent grievance submission, consent capture, and sync batching."""

from datetime import datetime
from typing import Any, Literal
from uuid import UUID

from pydantic import BaseModel, Field, model_validator


class GrievanceCreateRequest(BaseModel):
    """Idempotent client grievance payload."""

    client_uuid: UUID
    channel: str = Field(min_length=2, max_length=32)
    category: str = Field(min_length=2, max_length=64)
    description: str = Field(min_length=3, max_length=4000)
    operator_id: UUID | None = None
    consent_log_id: UUID | None = None
    audio_asset_id: UUID | None = None
    media_asset_ids: list[UUID] = Field(default_factory=list, max_length=5)
    latitude: float | None = Field(default=None, ge=-90.0, le=90.0)
    longitude: float | None = Field(default=None, ge=-180.0, le=180.0)
    location_label: str | None = Field(default=None, max_length=160)
    client_created_at: datetime | None = None

    @model_validator(mode="after")
    def _validate_coordinates(self) -> "GrievanceCreateRequest":
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("latitude and longitude must both be provided together")
        return self


class GrievanceCreateResponse(BaseModel):
    """Canonical server response stored in sync_receipt and returned on replays."""

    id: UUID
    client_uuid: UUID
    tracking_id: str
    tenant_id: UUID
    reporter_id: UUID
    operator_id: UUID | None = None
    consent_log_id: UUID | None = None
    channel: str
    category: str
    department_id: UUID | None = None
    assignee_id: UUID | None = None
    description: str
    audio_asset_id: UUID | None = None
    media_asset_ids: list[UUID] = Field(default_factory=list)
    transcript_status: str
    status: str
    priority: str
    location_label: str | None = None
    urgency_score: int | None = None
    sla_due_at: datetime | None = None
    cluster_id: UUID | None = None
    created_at: datetime
    updated_at: datetime


class ConsentCreateRequest(BaseModel):
    """Offline consent capture payload synced via batch outbox."""

    client_uuid: UUID
    purpose: str = Field(min_length=2, max_length=120)
    mode: str = Field(min_length=2, max_length=32)
    beneficiary_id: UUID | None = None
    operator_id: UUID | None = None
    client_created_at: datetime | None = None


class ConsentCreateResponse(BaseModel):
    """Canonical stored consent response."""

    id: UUID
    client_uuid: UUID
    tenant_id: UUID
    user_id: UUID | None = None
    beneficiary_id: UUID | None = None
    operator_id: UUID | None = None
    purpose: str
    mode: str
    created_at: datetime


class SyncBatchItem(BaseModel):
    """One offline outbox item inside a batch sync call."""

    entity_type: Literal["grievance", "consent", "inspection_report"]
    client_uuid: UUID
    payload: dict[str, Any]


class SyncBatchRequest(BaseModel):
    """Batch upload of offline outbox items."""

    items: list[SyncBatchItem] = Field(min_length=1, max_length=50)


class SyncBatchResultItem(BaseModel):
    """Per-item reconciliation outcome returned by batch sync."""

    client_uuid: UUID
    entity_type: str
    server_id: UUID
    replayed: bool
    server_tracking_id: str | None = None
    created_at: datetime


class SyncBatchResponse(BaseModel):
    """Canonical batch sync response stored under the batch Idempotency-Key."""

    results: list[SyncBatchResultItem]


DeltaResource = Literal[
    "notices",
    "directory",
    "works",
    "schemes",
    "feeds",
    "grievances",
    "inspection_tasks",
]


class DeltaChangeItem(BaseModel):
    """Single entity upsert or tombstone returned by delta sync."""

    id: UUID
    resource: DeltaResource
    tombstone: bool = False
    updated_at: datetime
    payload: dict[str, Any]


class DeltaChangesResponse(BaseModel):
    """Cursor-paginated delta sync response."""

    resource: DeltaResource
    cursor: str | None
    has_more: bool
    server_time: datetime
    items: list[DeltaChangeItem]
