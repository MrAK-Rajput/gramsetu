"""Offline batch and incremental delta synchronization endpoints."""

from typing import Annotated

from fastapi import APIRouter, Depends, Header, Query, Request, Response, status

from app.auth.dependencies import require_roles
from app.auth.roles import ALL_ROLES, AUTHENTICATED_ROLES
from app.auth.schemas import AuthContext
from app.schemas.sync import (
    DeltaChangesResponse,
    DeltaResource,
    SyncBatchRequest,
    SyncBatchResponse,
)
from app.services.sync_service import SyncService, parse_idempotency_key

router = APIRouter(tags=["sync"])


def get_sync_service(request: Request) -> SyncService:
    """Resolve the SyncService wired on FastAPI application state."""
    return SyncService(
        sync_repo=request.app.state.sync_repo,
        ai_client=getattr(request.app.state, "ai_client", None),
        inspection_repo=getattr(request.app.state, "inspection_repo", None),
    )


@router.post(
    "/sync/batch",
    response_model=SyncBatchResponse,
    status_code=status.HTTP_201_CREATED,
)
async def sync_batch(
    payload: SyncBatchRequest,
    response: Response,
    auth: Annotated[AuthContext, Depends(require_roles(*AUTHENTICATED_ROLES))],
    service: Annotated[SyncService, Depends(get_sync_service)],
    idempotency_key: Annotated[str | None, Header(alias="Idempotency-Key")] = None,
) -> SyncBatchResponse:
    """Process a batch of offline outbox items with idempotency protection."""
    parsed_key = parse_idempotency_key(idempotency_key)
    result, replayed = await service.process_batch(
        auth=auth,
        batch_idempotency_key=parsed_key,
        request=payload,
    )
    if replayed:
        response.status_code = status.HTTP_200_OK
        response.headers["X-Idempotent-Replay"] = "true"
    return result


@router.get("/sync/changes", response_model=DeltaChangesResponse, status_code=status.HTTP_200_OK)
async def get_sync_changes(
    resource: DeltaResource,
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[SyncService, Depends(get_sync_service)],
    cursor: str | None = None,
    limit: Annotated[int, Query(ge=1, le=100)] = 50,
) -> DeltaChangesResponse:
    """Return cursor-paginated delta upserts and tombstones for the requested resource."""
    return await service.get_delta_changes(
        auth=auth,
        resource=resource,
        cursor=cursor,
        limit=limit,
    )
