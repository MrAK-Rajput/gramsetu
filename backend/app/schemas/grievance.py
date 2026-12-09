"""Pydantic schemas for grievance lifecycle, timeline events, public tracking, and admin ops."""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator

GrievanceStatus = Literal[
    "SUBMITTED",
    "ASSIGNED",
    "IN_PROGRESS",
    "RESOLVED",
    "VERIFIED_CLOSED",
    "REOPENED",
]

GrievancePriority = Literal["low", "normal", "high", "urgent"]


class GrievanceSummaryResponse(BaseModel):
    """Tenant-scoped grievance representation returned to owner, Sahayak, or officials."""

    id: UUID
    tracking_id: str
    client_uuid: UUID
    tenant_id: UUID
    reporter_id: UUID
    operator_id: UUID | None = None
    consent_log_id: UUID | None = None
    channel: str
    category: str
    department_id: UUID | None = None
    description: str
    audio_asset_id: UUID | None = None
    transcript_status: str
    status: str
    priority: str
    latitude: float | None = None
    longitude: float | None = None
    created_at: datetime
    updated_at: datetime


class GrievanceListResponse(BaseModel):
    """List of grievances visible to caller inside their tenant."""

    items: list[GrievanceSummaryResponse]
    server_time: datetime


class GrievanceEventResponse(BaseModel):
    """Single timeline transition or citizen feedback event."""

    id: UUID
    grievance_id: UUID
    from_status: str | None = None
    to_status: str
    actor_id: UUID
    note: str | None = None
    created_at: datetime


class GrievanceEventListResponse(BaseModel):
    """Ordered status/feedback timeline for a single grievance."""

    grievance_id: UUID
    tracking_id: str
    events: list[GrievanceEventResponse]


class PublicTrackingEventResponse(BaseModel):
    """PII-free status transition entry for public assisted tracking."""

    from_status: str | None = None
    to_status: str
    created_at: datetime


class PublicGrievanceTrackingResponse(BaseModel):
    """PII-free grievance status timeline exposed on /grievances/track/{tracking_id}."""

    tracking_id: str
    tenant_id: UUID
    category: str
    status: str
    priority: str
    created_at: datetime
    updated_at: datetime
    events: list[PublicTrackingEventResponse]


class GrievanceReopenRequest(BaseModel):
    """Citizen/Sahayak request to reopen a resolved/closed ticket."""

    model_config = ConfigDict(extra="forbid")

    reason: str = Field(min_length=3, max_length=1000)


class GrievanceFeedbackRequest(BaseModel):
    """Citizen/Sahayak satisfaction feedback on a grievance."""

    model_config = ConfigDict(extra="forbid")

    rating: int = Field(ge=1, le=5)
    comment: str | None = Field(default=None, max_length=1000)


class GrievanceAssignRequest(BaseModel):
    """Official/admin assignment of a grievance to a Panchayat department/priority."""

    model_config = ConfigDict(extra="forbid")

    department_id: UUID | None = None
    assignee_id: UUID | None = None
    priority: GrievancePriority | None = None
    note: str | None = Field(default=None, max_length=1000)

    @model_validator(mode="after")
    def _require_target(self) -> "GrievanceAssignRequest":
        if self.department_id is None and self.assignee_id is None and self.priority is None:
            raise ValueError("Provide department_id, assignee_id, or priority")
        return self


class GrievanceStatusUpdateRequest(BaseModel):
    """Official/admin grievance status update with optional note."""

    model_config = ConfigDict(extra="forbid")

    to_status: GrievanceStatus
    note: str | None = Field(default=None, max_length=1000)


class GrievanceClassifyRequest(BaseModel):
    """Input text for deterministic Phase 5 grievance categorization preview."""

    model_config = ConfigDict(extra="forbid")

    description: str = Field(min_length=3, max_length=4000)


class GrievanceClassifyResponse(BaseModel):
    """Deterministic classification result with recommended department mapping."""

    category: str
    confidence: float
    department_id: UUID | None = None
    department_name: str
    matched_rules: list[str]
    classifier_version: str
