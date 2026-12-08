"""Idempotent grievance submission endpoints."""

from typing import Annotated

from fastapi import APIRouter, Depends, Header, Request, Response, status

from app.auth.dependencies import require_roles
from app.auth.roles import Role
from app.auth.schemas import AuthContext
from app.schemas.sync import GrievanceCreateRequest, GrievanceCreateResponse
from app.services.sync_service import SyncService, parse_idempotency_key

router = APIRouter(tags=["grievances"])


def get_sync_service(request: Request) -> SyncService:
    """Resolve the SyncService wired on FastAPI application state."""
    return SyncService(sync_repo=request.app.state.sync_repo)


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
