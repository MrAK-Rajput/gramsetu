"""Offline batch synchronization endpoints."""

from typing import Annotated

from fastapi import APIRouter, Depends, Header, Request, Response, status

from app.auth.dependencies import require_roles
from app.auth.roles import AUTHENTICATED_ROLES
from app.auth.schemas import AuthContext
from app.schemas.sync import SyncBatchRequest, SyncBatchResponse
from app.services.sync_service import SyncService, parse_idempotency_key

router = APIRouter(tags=["sync"])


def get_sync_service(request: Request) -> SyncService:
    """Resolve the SyncService wired on FastAPI application state."""
    return SyncService(sync_repo=request.app.state.sync_repo)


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
