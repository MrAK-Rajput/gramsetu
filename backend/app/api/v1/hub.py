"""Panchayat hub public and admin endpoints (notices, directory, charter, works, feeds)."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Request, status

from app.auth.dependencies import require_roles
from app.auth.roles import ALL_ROLES, OFFICIAL_ROLES
from app.auth.schemas import AuthContext
from app.schemas.hub import (
    AdminFeedRefreshRequest,
    CharterResponse,
    DirectoryListResponse,
    FeedCacheResponse,
    NoticeCreateRequest,
    NoticeExpireSweepResponse,
    NoticeListResponse,
    NoticeResponse,
    NoticeUpdateRequest,
    PublicWorkListResponse,
)
from app.services.hub_service import HubService

router = APIRouter(tags=["panchayat-hub"])


def get_hub_service(request: Request) -> HubService:
    """Resolve the HubService wired on FastAPI application state."""
    return HubService(
        hub_repo=request.app.state.hub_repo,
        storage_service=request.app.state.storage_service,
        tts_synthesizer=request.app.state.tts_synthesizer,
        feed_adapter=request.app.state.feed_adapter,
    )


@router.get("/notices", response_model=NoticeListResponse)
async def list_notices(
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
    category: str | None = None,
    lang: str | None = None,
) -> NoticeListResponse:
    """List active, non-expired Gram Panchayat notices (all roles including guest)."""
    return await service.list_notices(auth=auth, category=category, lang=lang)


@router.get("/notices/{notice_id}", response_model=NoticeResponse)
async def get_notice(
    notice_id: UUID,
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
    lang: str | None = None,
) -> NoticeResponse:
    """Fetch one active, non-expired notice detail with audio URL when available."""
    return await service.get_notice(auth=auth, notice_id=notice_id, lang=lang)


@router.post(
    "/admin/notices",
    response_model=NoticeResponse,
    status_code=status.HTTP_201_CREATED,
)
async def create_admin_notice(
    payload: NoticeCreateRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
) -> NoticeResponse:
    """Publish a tenant notice (official/admin only, audit-logged, optional server TTS)."""
    return await service.publish_notice(auth=auth, payload=payload)


@router.patch("/admin/notices/{notice_id}", response_model=NoticeResponse)
async def update_admin_notice(
    notice_id: UUID,
    payload: NoticeUpdateRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
) -> NoticeResponse:
    """Update an existing tenant notice (official/admin only, audit-logged)."""
    return await service.update_notice(auth=auth, notice_id=notice_id, payload=payload)


@router.delete("/admin/notices/{notice_id}", response_model=NoticeResponse)
async def archive_admin_notice(
    notice_id: UUID,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
) -> NoticeResponse:
    """Archive a notice so delta sync emits a tombstone (official/admin only, audit-logged)."""
    return await service.archive_notice(auth=auth, notice_id=notice_id)


@router.post("/admin/notices/expire-stale", response_model=NoticeExpireSweepResponse)
async def expire_stale_notices(
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
) -> NoticeExpireSweepResponse:
    """Mark expired published notices as expired for delta tombstone emission."""
    return await service.expire_stale_notices(auth=auth)


@router.get("/directory", response_model=DirectoryListResponse)
async def list_directory(
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
    role_type: str | None = None,
) -> DirectoryListResponse:
    """List Gram Panchayat representatives and local public facilities."""
    return await service.list_directory(auth=auth, role_type=role_type)


@router.get("/works", response_model=PublicWorkListResponse)
async def list_works(
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
    status_filter: str | None = None,
) -> PublicWorkListResponse:
    """List Gram Panchayat public works status entries."""
    return await service.list_works(auth=auth, status_filter=status_filter)


@router.get("/charter", response_model=CharterResponse)
async def get_charter(
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
) -> CharterResponse:
    """Return the Gram Panchayat Citizen Charter service commitments."""
    return await service.get_charter(auth=auth)


@router.get("/feeds/weather", response_model=FeedCacheResponse)
async def get_weather_feed(
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
    refresh: bool = False,
) -> FeedCacheResponse:
    """Return cached IMD-adapted district weather card for caller's Gram Panchayat."""
    return await service.get_feed(auth=auth, source_type="weather", force_refresh=refresh)


@router.get("/feeds/mandi", response_model=FeedCacheResponse)
async def get_mandi_feed(
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
    refresh: bool = False,
) -> FeedCacheResponse:
    """Return cached Agmarknet-adapted local mandi price card."""
    return await service.get_feed(auth=auth, source_type="mandi", force_refresh=refresh)


@router.get("/feeds/portals", response_model=FeedCacheResponse)
async def get_portals_feed(
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
    refresh: bool = False,
) -> FeedCacheResponse:
    """Return read-only official statutory portal deep-links per ADR-0006."""
    return await service.get_feed(auth=auth, source_type="portal", force_refresh=refresh)


@router.post("/admin/feeds/refresh", response_model=list[FeedCacheResponse])
async def refresh_admin_feeds(
    payload: AdminFeedRefreshRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    service: Annotated[HubService, Depends(get_hub_service)],
) -> list[FeedCacheResponse]:
    """Explicitly refresh weather/mandi/portal feed caches with audit logging."""
    return await service.admin_refresh_feeds(auth=auth, source_types=payload.source_types)
