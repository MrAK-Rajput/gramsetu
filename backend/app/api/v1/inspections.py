"""Field inspection endpoints (`/inspections/tasks`, `/inspections/reports`, admin tasks)."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Header, Request, Response, status

from app.auth.dependencies import require_roles
from app.auth.roles import OFFICIAL_ROLES, Role
from app.auth.schemas import AuthContext
from app.schemas.inspection import (
    InspectionReportCreateRequest,
    InspectionReportResponse,
    InspectionTaskCreateRequest,
    InspectionTaskListResponse,
    InspectionTaskResponse,
)
from app.services.inspection_service import InspectionService

router = APIRouter(tags=["inspections"])


def get_inspection_service(request: Request) -> InspectionService:
    """Resolve InspectionService wired onto application.state."""
    return InspectionService(inspection_repo=request.app.state.inspection_repo)


@router.get("/inspections/tasks", response_model=InspectionTaskListResponse)
async def list_inspection_tasks(
    auth: Annotated[AuthContext, Depends(require_roles(Role.FIELD_WORKER, *OFFICIAL_ROLES))],
    service: Annotated[InspectionService, Depends(get_inspection_service)],
    status_filter: str | None = None,
) -> InspectionTaskListResponse:
    """List inspection tasks for the caller's Gram Panchayat (field_worker filtered to self)."""
    return await service.list_tasks(auth=auth, status_filter=status_filter)


@router.post(
    "/admin/inspection-tasks",
    response_model=InspectionTaskResponse,
    status_code=status.HTTP_201_CREATED,
)
async def create_admin_inspection_task(
    payload: InspectionTaskCreateRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[InspectionService, Depends(get_inspection_service)],
) -> InspectionTaskResponse:
    """Create and assign an inspection task to a field worker or official (official/admin only)."""
    return await service.create_task(auth=auth, payload=payload)


@router.post(
    "/inspections/reports",
    response_model=InspectionReportResponse,
    status_code=status.HTTP_201_CREATED,
)
async def submit_inspection_report(
    payload: InspectionReportCreateRequest,
    response: Response,
    idempotency_key: Annotated[UUID, Header(alias="Idempotency-Key")],
    auth: Annotated[AuthContext, Depends(require_roles(Role.FIELD_WORKER, *OFFICIAL_ROLES))],
    service: Annotated[InspectionService, Depends(get_inspection_service)],
) -> InspectionReportResponse:
    """Submit an inspection report idempotently (returns 200 on replay, 201 on create)."""
    result, replayed = await service.submit_report(
        auth=auth,
        idempotency_key=idempotency_key,
        payload=payload,
    )
    if replayed:
        response.status_code = status.HTTP_200_OK
    return result
