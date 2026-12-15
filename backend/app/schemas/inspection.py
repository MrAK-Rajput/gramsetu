"""Pydantic schemas for field worker inspection tasks and idempotent inspection reports."""

from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator


class InspectionTaskCreateRequest(BaseModel):
    """Official/admin request to assign a field inspection task within a Gram Panchayat."""

    model_config = ConfigDict(extra="forbid")

    assignee_id: UUID
    title: str = Field(min_length=3, max_length=240)
    checklist_items: list[str] = Field(min_length=1, max_length=30)
    latitude: float | None = Field(default=None, ge=-90.0, le=90.0)
    longitude: float | None = Field(default=None, ge=-180.0, le=180.0)
    due_at: datetime | None = None

    @model_validator(mode="after")
    def _validate_coordinates(self) -> "InspectionTaskCreateRequest":
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("latitude and longitude must both be provided together")
        return self


class InspectionTaskResponse(BaseModel):
    """Canonical representation of a Gram Panchayat field inspection task."""

    id: UUID
    tenant_id: UUID
    assignee_id: UUID
    title: str
    checklist_json: dict[str, Any]
    latitude: float | None = None
    longitude: float | None = None
    status: str
    due_at: datetime | None = None
    updated_at: datetime


class InspectionTaskListResponse(BaseModel):
    """List wrapper for field inspection tasks."""

    items: list[InspectionTaskResponse]
    server_time: datetime


class InspectionReportCreateRequest(BaseModel):
    """Idempotent field worker inspection report with optional photo evidence & GPS."""

    model_config = ConfigDict(extra="forbid")

    client_uuid: UUID
    task_id: UUID
    notes: str = Field(min_length=2, max_length=4000)
    evidence_asset_ids: list[UUID] = Field(default_factory=list, max_length=10)
    checklist_completed: list[str] = Field(default_factory=list, max_length=30)
    latitude: float | None = Field(default=None, ge=-90.0, le=90.0)
    longitude: float | None = Field(default=None, ge=-180.0, le=180.0)
    mark_completed: bool = True

    @model_validator(mode="after")
    def _validate_coordinates(self) -> "InspectionReportCreateRequest":
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("latitude and longitude must both be provided together")
        return self


class InspectionReportResponse(BaseModel):
    """Canonical stored inspection report cached in sync_receipt for replay safety."""

    id: UUID
    client_uuid: UUID
    tenant_id: UUID
    task_id: UUID
    author_id: UUID
    notes: str
    evidence_asset_ids: list[str]
    latitude: float | None = None
    longitude: float | None = None
    task_status: str
    created_at: datetime
