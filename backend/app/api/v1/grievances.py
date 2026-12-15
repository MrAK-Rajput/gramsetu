"""Idempotent grievance submission, lifecycle, timeline, tracking, and admin endpoints."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Header, Query, Request, Response, status

from app.auth.dependencies import require_roles
from app.auth.roles import OFFICIAL_ROLES, Role
from app.auth.schemas import AuthContext
from app.schemas.grievance import (
    AdminMetricsResponse,
    AssignableUserListResponse,
    DepartmentCreateRequest,
    DepartmentListResponse,
    DepartmentSummaryItem,
    DuplicateCheckRequest,
    DuplicateCheckResponse,
    GrievanceAssignRequest,
    GrievanceClassifyRequest,
    GrievanceClassifyResponse,
    GrievanceEventListResponse,
    GrievanceEventResponse,
    GrievanceFeedbackRequest,
    GrievanceListResponse,
    GrievanceReopenRequest,
    GrievanceStatusUpdateRequest,
    GrievanceSummaryResponse,
    GrievanceVerifyRequest,
    PublicGrievanceTrackingResponse,
    SlaBreachCheckResponse,
)
from app.schemas.sync import GrievanceCreateRequest, GrievanceCreateResponse
from app.services.grievance_service import GRIEVANCE_READ_ROLES, GrievanceService
from app.services.sync_service import SyncService, parse_idempotency_key
from app.services.voice_worker import process_pending_voice_grievances

router = APIRouter(tags=["grievances"])


def get_sync_service(request: Request) -> SyncService:
    """Resolve the SyncService wired on FastAPI application state."""
    return SyncService(
        sync_repo=request.app.state.sync_repo,
        ai_client=getattr(request.app.state, "ai_client", None),
    )


def get_grievance_service(request: Request) -> GrievanceService:
    """Resolve the GrievanceService wired on FastAPI application state."""
    return GrievanceService(
        grievance_repo=request.app.state.grievance_repo,
        ai_client=getattr(request.app.state, "ai_client", None),
    )


@router.post(
    "/grievances",
    response_model=GrievanceCreateResponse,
    status_code=status.HTTP_201_CREATED,
)
async def create_grievance(
    payload: GrievanceCreateRequest,
    response: Response,
    auth: Annotated[AuthContext, Depends(require_roles(Role.RESIDENT, Role.SAHAYAK))],
    service: Annotated[SyncService, Depends(get_sync_service)],
    idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None,
) -> GrievanceCreateResponse:
    """Create a grievance idempotently using Idempotency-Key and sync_receipt."""
    parsed_key = parse_idempotency_key(idempotency_key)
    result, replayed = await service.submit_grievance(
        auth=auth,
        idempotency_key=parsed_key,
        payload=payload,
    )
    if replayed:
        response.status_code = status.HTTP_200_OK
        response.headers["X-Idempotent-Replay"] = "true"
    return result


@router.post("/grievances/classify", response_model=GrievanceClassifyResponse)
async def classify_grievance_preview(
    payload: GrievanceClassifyRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*GRIEVANCE_READ_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> GrievanceClassifyResponse:
    """Deterministically classify complaint text and resolve tenant department."""
    return await service.classify_preview(auth=auth, description=payload.description)


@router.post("/grievances/duplicate-check", response_model=DuplicateCheckResponse)
async def check_duplicate_grievances(
    payload: DuplicateCheckRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*GRIEVANCE_READ_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> DuplicateCheckResponse:
    """Check nearby open grievances (PostGIS ST_DWithin + window) with text-only fallback."""
    return await service.check_duplicates(auth=auth, payload=payload)


@router.get("/grievances", response_model=GrievanceListResponse)
async def list_grievances(
    auth: Annotated[AuthContext, Depends(require_roles(*GRIEVANCE_READ_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
    status_filter: str | None = None,
    category: str | None = None,
    sort: str = "priority_sla",
    limit: int = Query(default=50, ge=1, le=200),
    offset: int = Query(default=0, ge=0),
) -> GrievanceListResponse:
    """List tenant-scoped grievances ordered by priority/SLA or newest."""
    return await service.list_grievances(
        auth=auth,
        status_filter=status_filter,
        category=category,
        sort=sort,
        limit=limit,
        offset=offset,
    )


@router.get("/grievances/track/{tracking_id}", response_model=PublicGrievanceTrackingResponse)
async def track_grievance_public(
    tracking_id: str,
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> PublicGrievanceTrackingResponse:
    """Public PII-free grievance status timeline lookup by tracking_id."""
    return await service.track_public(tracking_id=tracking_id)


@router.get("/grievances/{grievance_id}", response_model=GrievanceSummaryResponse)
async def get_grievance(
    grievance_id: UUID,
    auth: Annotated[AuthContext, Depends(require_roles(*GRIEVANCE_READ_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> GrievanceSummaryResponse:
    """Get a single grievance enforcing RBAC ownership and tenant isolation."""
    return await service.get_grievance(auth=auth, grievance_id=grievance_id)


@router.get("/grievances/{grievance_id}/events", response_model=GrievanceEventListResponse)
async def get_grievance_events(
    grievance_id: UUID,
    auth: Annotated[AuthContext, Depends(require_roles(*GRIEVANCE_READ_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> GrievanceEventListResponse:
    """Get ordered status and feedback events for one grievance."""
    return await service.list_events(auth=auth, grievance_id=grievance_id)


@router.post("/grievances/{grievance_id}/reopen", response_model=GrievanceSummaryResponse)
async def reopen_grievance(
    grievance_id: UUID,
    payload: GrievanceReopenRequest,
    response: Response,
    auth: Annotated[AuthContext, Depends(require_roles(Role.RESIDENT, Role.SAHAYAK))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
    idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None,
) -> GrievanceSummaryResponse:
    """Reopen a resolved/closed grievance idempotently with a reason."""
    parsed_key = parse_idempotency_key(idempotency_key)
    result, replayed = await service.reopen(
        auth=auth,
        grievance_id=grievance_id,
        idempotency_key=parsed_key,
        payload=payload,
    )
    if replayed:
        response.headers["X-Idempotent-Replay"] = "true"
    return result


@router.post(
    "/grievances/{grievance_id}/feedback",
    response_model=GrievanceEventResponse,
    status_code=status.HTTP_201_CREATED,
)
async def submit_grievance_feedback(
    grievance_id: UUID,
    payload: GrievanceFeedbackRequest,
    response: Response,
    auth: Annotated[AuthContext, Depends(require_roles(Role.RESIDENT, Role.SAHAYAK))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
    idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None,
) -> GrievanceEventResponse:
    """Record idempotent citizen feedback without altering ticket status."""
    parsed_key = parse_idempotency_key(idempotency_key)
    result, replayed = await service.submit_feedback(
        auth=auth,
        grievance_id=grievance_id,
        idempotency_key=parsed_key,
        payload=payload,
    )
    if replayed:
        response.status_code = status.HTTP_200_OK
        response.headers["X-Idempotent-Replay"] = "true"
    return result


@router.post(
    "/grievances/{grievance_id}/verify",
    response_model=GrievanceSummaryResponse,
)
async def verify_grievance_resolution(
    grievance_id: UUID,
    payload: GrievanceVerifyRequest,
    response: Response,
    auth: Annotated[AuthContext, Depends(require_roles(Role.RESIDENT, Role.SAHAYAK))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
    idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None,
) -> GrievanceSummaryResponse:
    """Citizen/Sahayak confirmation closing a RESOLVED ticket as VERIFIED_CLOSED."""
    parsed_key = parse_idempotency_key(idempotency_key)
    result, replayed = await service.verify_resolution(
        auth=auth,
        grievance_id=grievance_id,
        idempotency_key=parsed_key,
        payload=payload,
    )
    if replayed:
        response.headers["X-Idempotent-Replay"] = "true"
    return result


@router.post("/admin/grievances/{grievance_id}/assign", response_model=GrievanceSummaryResponse)
async def assign_grievance(
    grievance_id: UUID,
    payload: GrievanceAssignRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> GrievanceSummaryResponse:
    """Assign grievance department/responder/priority (official/admin only, audit-logged)."""
    return await service.assign_grievance(auth=auth, grievance_id=grievance_id, payload=payload)


@router.post("/admin/grievances/{grievance_id}/status", response_model=GrievanceSummaryResponse)
async def update_grievance_status(
    grievance_id: UUID,
    payload: GrievanceStatusUpdateRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> GrievanceSummaryResponse:
    """Update grievance workflow status (official/admin only, audit-logged)."""
    return await service.update_status(auth=auth, grievance_id=grievance_id, payload=payload)


@router.get("/admin/metrics", response_model=AdminMetricsResponse)
async def get_admin_metrics(
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES, Role.VERIFIER))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> AdminMetricsResponse:
    """Return tenant-scoped grievance counts, resolution time, notices, and departments."""
    return await service.get_metrics(auth=auth)


@router.post("/admin/grievances/{grievance_id}/retriage", response_model=GrievanceSummaryResponse)
async def retriage_grievance(
    grievance_id: UUID,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> GrievanceSummaryResponse:
    """Re-run deep AI triage and SLA/cluster scoring for one grievance."""
    return await service.retriage_grievance(auth=auth, grievance_id=grievance_id)


@router.post("/admin/sla/check-breaches", response_model=SlaBreachCheckResponse)
async def check_sla_breaches(
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> SlaBreachCheckResponse:
    """Escalate overdue open grievances one priority tier with audit logs."""
    return await service.check_sla_breaches(auth=auth)


@router.get("/admin/departments", response_model=DepartmentListResponse)
async def list_admin_departments(
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES, Role.VERIFIER))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> DepartmentListResponse:
    """List routing departments in caller's Gram Panchayat."""
    return await service.list_departments(auth=auth)


@router.post(
    "/admin/departments",
    response_model=DepartmentSummaryItem,
    status_code=status.HTTP_201_CREATED,
)
async def create_admin_department(
    payload: DepartmentCreateRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> DepartmentSummaryItem:
    """Create a new Gram Panchayat department for grievance forwarding & RAG alignment."""
    return await service.create_department(auth=auth, payload=payload)


@router.get("/admin/users/assignable", response_model=AssignableUserListResponse)
async def list_assignable_users(
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[GrievanceService, Depends(get_grievance_service)],
) -> AssignableUserListResponse:
    """List active field workers/officials sorted by lowest open workload."""
    return await service.list_assignable_users(auth=auth)


@router.post("/admin/grievances/process-voice")
async def process_pending_voice_queue(
    request: Request,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
) -> dict[str, int]:
    """Trigger immediate transcription and AI triage for pending voice grievances."""
    count = await process_pending_voice_grievances(
        session_factory=request.app.state.db_manager.session_factory,
        ai_client=request.app.state.ai_client,
        storage_service=request.app.state.storage_service,
        tenant_id=auth.tenant_id,
    )
    return {"processed": count}
