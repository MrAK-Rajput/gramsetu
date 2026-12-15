"""Pydantic schemas for grievance lifecycle, timeline events, public tracking, and admin ops."""

from datetime import datetime
from typing import Any, Literal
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
    assignee_id: UUID | None = None
    description: str
    audio_asset_id: UUID | None = None
    media_asset_ids: list[UUID] = Field(default_factory=list)
    transcript_status: str
    status: str
    priority: str
    urgency_score: int | None = None
    sla_due_at: datetime | None = None
    cluster_id: UUID | None = None
    ai_triage: dict[str, Any] | None = None
    latitude: float | None = None
    longitude: float | None = None
    created_at: datetime
    updated_at: datetime


class GrievanceListResponse(BaseModel):
    """Paginated list of grievances visible to caller inside their tenant."""

    items: list[GrievanceSummaryResponse]
    total: int = 0
    limit: int = 50
    offset: int = 0
    has_more: bool = False
    next_offset: int | None = None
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

    id: UUID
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
    """Official/admin assignment or override of department/assignee/category/priority/status."""

    model_config = ConfigDict(extra="forbid")

    category: str | None = Field(default=None, min_length=2, max_length=64)
    department_id: UUID | None = None
    assignee_id: UUID | None = None
    priority: GrievancePriority | None = None
    sla_due_at: datetime | None = None
    status: GrievanceStatus | None = None
    note: str | None = Field(default=None, max_length=1000)

    @model_validator(mode="after")
    def _require_target(self) -> "GrievanceAssignRequest":
        if (
            self.category is None
            and self.department_id is None
            and self.assignee_id is None
            and self.priority is None
            and self.sla_due_at is None
            and self.status is None
        ):
            raise ValueError(
                "Provide category, department_id, assignee_id, priority, sla_due_at, or status"
            )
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


DuplicateMatchMode = Literal["spatial_and_text", "text_only"]


class DuplicateCheckRequest(BaseModel):
    """Candidate duplicate query using PostGIS radius + time window or text fallback."""

    model_config = ConfigDict(extra="forbid")

    description: str = Field(min_length=3, max_length=4000)
    category: str | None = Field(default=None, max_length=64)
    latitude: float | None = Field(default=None, ge=-90.0, le=90.0)
    longitude: float | None = Field(default=None, ge=-180.0, le=180.0)
    radius_meters: int = Field(default=500, ge=50, le=10000)
    window_days: int = Field(default=30, ge=1, le=365)

    @model_validator(mode="after")
    def _validate_coordinates(self) -> "DuplicateCheckRequest":
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("latitude and longitude must both be provided together")
        return self


class DuplicateCandidateItem(BaseModel):
    """Nearby/similar open grievance returned as a non-blocking duplicate warning."""

    id: UUID
    tracking_id: str
    category: str
    status: str
    description: str
    distance_meters: float | None = None
    text_similarity: float
    vector_similarity: float | None = None
    created_at: datetime


class DuplicateCheckResponse(BaseModel):
    """Response from POST /v1/grievances/duplicate-check."""

    match_mode: DuplicateMatchMode
    radius_meters: int
    window_days: int
    candidates: list[DuplicateCandidateItem]


class GrievanceVerifyRequest(BaseModel):
    """Citizen/Sahayak verification closing a RESOLVED grievance as VERIFIED_CLOSED."""

    model_config = ConfigDict(extra="forbid")

    rating: int | None = Field(default=5, ge=1, le=5)
    note: str | None = Field(default=None, max_length=1000)


class DepartmentSummaryItem(BaseModel):
    """Panchayat department entry returned inside admin analytics/routing payloads."""

    id: UUID
    name: str
    contact: str


class AdminMetricsResponse(BaseModel):
    """Tenant-scoped Panchayat analytics summary for the web admin console."""

    tenant_id: UUID
    total_grievances: int
    open_grievances: int
    resolved_grievances: int
    verified_closed_grievances: int
    avg_resolution_hours: float | None = None
    by_status: dict[str, int]
    by_category: dict[str, int]
    active_notices: int
    pending_corpus_documents: int
    departments: list[DepartmentSummaryItem]
    server_time: datetime


class DepartmentCreateRequest(BaseModel):
    """Admin/official request to create a routing department in the Gram Panchayat."""

    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=2, max_length=120)
    contact: str = Field(min_length=2, max_length=160)


class DepartmentListResponse(BaseModel):
    """Tenant departments available for grievance routing."""

    items: list[DepartmentSummaryItem]


class AssignableUserItem(BaseModel):
    """Tenant staff member eligible for grievance forwarding (`field_worker` / `official`)."""

    id: UUID
    username: str
    role: str
    active_grievances: int


class AssignableUserListResponse(BaseModel):
    """List of assignable Panchayat staff ordered by lowest active workload."""

    items: list[AssignableUserItem]


class SlaBreachCheckResponse(BaseModel):
    """Summary of SLA breach scan and priority escalations performed."""

    checked_at: datetime
    breached_count: int
    escalated_ids: list[UUID]
