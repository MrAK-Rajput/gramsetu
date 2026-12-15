"""Presigned media upload endpoints (`/media/*`)."""

from typing import Annotated
from uuid import uuid4

from fastapi import APIRouter, Depends, Query, Request, status

from app.auth.dependencies import require_roles
from app.auth.roles import AUTHENTICATED_ROLES, OFFICIAL_ROLES
from app.auth.schemas import AuthContext
from app.core.config import Settings
from app.core.errors import ProblemDetailError
from app.repositories.media_repo import SqlAlchemyMediaRepository
from app.schemas.media import (
    ALLOWED_MEDIA_MIMES,
    MIME_EXTENSION_MAP,
    MediaCleanupResponse,
    MediaUploadUrlRequest,
    MediaUploadUrlResponse,
)
from app.services.storage_service import ObjectStorageService

router = APIRouter(tags=["media"])


def get_media_repo(request: Request) -> SqlAlchemyMediaRepository:
    """Resolve media repository from FastAPI state."""
    repo: SqlAlchemyMediaRepository = request.app.state.media_repo
    return repo


def get_storage_service(request: Request) -> ObjectStorageService:
    """Resolve object storage signer from FastAPI state."""
    service: ObjectStorageService = request.app.state.storage_service
    return service


def get_app_settings(request: Request) -> Settings:
    """Resolve Settings from FastAPI state."""
    settings: Settings = request.app.state.settings
    return settings


@router.post(
    "/media/upload-url",
    response_model=MediaUploadUrlResponse,
    status_code=status.HTTP_201_CREATED,
)
async def create_media_upload_url(
    payload: MediaUploadUrlRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*AUTHENTICATED_ROLES))],
    media_repo: Annotated[SqlAlchemyMediaRepository, Depends(get_media_repo)],
    storage_service: Annotated[ObjectStorageService, Depends(get_storage_service)],
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> MediaUploadUrlResponse:
    """Issue a short-lived presigned PUT URL after enforcing RBAC, MIME allowlist, and size cap."""
    if auth.user_id is None:
        raise ProblemDetailError(
            status_code=status.HTTP_403_FORBIDDEN,
            title="Forbidden",
            detail="Guest users cannot upload media assets.",
            error_type="https://gramsetu.local/problems/forbidden-role",
        )

    normalized_mime = payload.mime.strip().lower()
    if normalized_mime not in ALLOWED_MEDIA_MIMES:
        raise ProblemDetailError(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            title="Unsupported Media Type",
            detail=f"MIME type '{normalized_mime}' is not allowed for grievance or field media.",
            error_type="https://gramsetu.local/problems/unsupported-media-mime",
        )

    max_bytes = settings.max_upload_size_mb * 1024 * 1024
    if payload.size_bytes > max_bytes:
        raise ProblemDetailError(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            title="Media File Too Large",
            detail=f"Media size {payload.size_bytes} bytes exceeds {max_bytes} byte limit.",
            error_type="https://gramsetu.local/problems/media-too-large",
        )

    asset_id = uuid4()
    ext = MIME_EXTENSION_MAP[normalized_mime]
    object_key = f"{auth.tenant_id}/{auth.user_id}/{asset_id}.{ext}"
    asset = await media_repo.create_media_asset(
        asset_id=asset_id,
        tenant_id=auth.tenant_id,
        owner_id=auth.user_id,
        object_key=object_key,
        mime=normalized_mime,
        size_bytes=payload.size_bytes,
        checksum=payload.checksum.lower(),
    )
    upload_url = storage_service.presign_put(
        object_key=asset.object_key,
        content_type=asset.mime,
        expires_in_seconds=settings.media_presign_ttl_seconds,
    )
    return MediaUploadUrlResponse(
        media_asset_id=asset.id,
        object_key=asset.object_key,
        upload_url=upload_url,
        headers={"Content-Type": asset.mime},
        expires_in_seconds=settings.media_presign_ttl_seconds,
    )


@router.post(
    "/admin/media/cleanup-orphans",
    response_model=MediaCleanupResponse,
    status_code=status.HTTP_200_OK,
)
async def cleanup_orphaned_media(
    auth: Annotated[AuthContext, Depends(require_roles(*OFFICIAL_ROLES))],
    media_repo: Annotated[SqlAlchemyMediaRepository, Depends(get_media_repo)],
    storage_service: Annotated[ObjectStorageService, Depends(get_storage_service)],
    ttl_hours: Annotated[int, Query(ge=0, le=720)] = 24,
) -> MediaCleanupResponse:
    """Purge unreferenced MediaAsset uploads older than TTL (official/admin only, audit-logged)."""
    deleted_ids, checked_before = await media_repo.cleanup_orphaned_media(
        tenant_id=auth.tenant_id,
        actor_id=auth.user_id,
        storage_service=storage_service,
        ttl_hours=ttl_hours,
    )
    return MediaCleanupResponse(
        deleted_count=len(deleted_ids),
        deleted_ids=deleted_ids,
        ttl_hours=ttl_hours,
        checked_before=checked_before,
    )
