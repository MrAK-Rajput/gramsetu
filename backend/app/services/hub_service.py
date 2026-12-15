"""Service layer for Panchayat hub notices, TTS synthesis, directory, charter, and feeds."""

from datetime import UTC, datetime
from uuid import UUID

from fastapi import status

from app.auth.roles import OFFICIAL_ROLES
from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.models.core import Notice
from app.repositories.hub_repo import SqlAlchemyHubRepository
from app.schemas.hub import (
    CharterResponse,
    CharterServiceItem,
    DirectoryEntryResponse,
    DirectoryListResponse,
    FeedCacheResponse,
    FeedSourceType,
    NoticeCreateRequest,
    NoticeExpireSweepResponse,
    NoticeListResponse,
    NoticeResponse,
    NoticeUpdateRequest,
    PublicWorkListResponse,
    PublicWorkResponse,
)
from app.services.hub_adapters import NoticeTtsSynthesizer, PublicFeedAdapter
from app.services.storage_service import ObjectStorageService


class HubService:
    """Coordinates Panchayat hub reads, role-guarded mutations, expiry sweeps, and adapters."""

    def __init__(
        self,
        *,
        hub_repo: SqlAlchemyHubRepository,
        storage_service: ObjectStorageService,
        tts_synthesizer: NoticeTtsSynthesizer,
        feed_adapter: PublicFeedAdapter,
    ) -> None:
        self._repo = hub_repo
        self._storage = storage_service
        self._tts = tts_synthesizer
        self._feeds = feed_adapter

    async def list_notices(
        self,
        *,
        auth: AuthContext,
        category: str | None = None,
        lang: str | None = None,
    ) -> NoticeListResponse:
        """List active, non-expired notices for caller's tenant."""
        now = datetime.now(UTC)
        rows = await self._repo.list_active_notices(
            tenant_id=auth.tenant_id,
            now=now,
            category=category,
        )
        return NoticeListResponse(
            items=[self._to_notice_response(n, obj_key, lang=lang) for n, obj_key in rows],
            server_time=now,
        )

    async def get_notice(
        self,
        *,
        auth: AuthContext,
        notice_id: UUID,
        lang: str | None = None,
    ) -> NoticeResponse:
        """Fetch one active, non-expired notice or raise 404."""
        now = datetime.now(UTC)
        row = await self._repo.get_active_notice(
            tenant_id=auth.tenant_id,
            notice_id=notice_id,
            now=now,
        )
        if row is None:
            raise ProblemDetailError(
                status_code=status.HTTP_404_NOT_FOUND,
                title="Notice Not Found",
                detail="Notice not found, expired, or unavailable in this Gram Panchayat.",
                error_type="https://gramsetu.local/problems/notice-not-found",
            )
        notice, object_key = row
        return self._to_notice_response(notice, object_key, lang=lang)

    async def publish_notice(
        self,
        *,
        auth: AuthContext,
        payload: NoticeCreateRequest,
    ) -> NoticeResponse:
        """Publish a notice as official/admin, invoking the non-blocking TTS hook when requested."""
        actor_id = self._require_official_actor(auth)
        audio_asset_id = payload.audio_asset_id
        tts_status = "provided" if audio_asset_id is not None else "not_requested"

        if audio_asset_id is None and payload.generate_tts:
            hook_res = await self._tts.synthesize_for_notice(
                tenant_id=auth.tenant_id,
                actor_id=actor_id,
                text=f"{payload.title}. {payload.body}",
                language=payload.tts_language,
            )
            audio_asset_id = hook_res.audio_asset_id
            tts_status = hook_res.tts_status

        notice, object_key = await self._repo.create_notice_with_audit(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            payload=payload,
            resolved_audio_asset_id=audio_asset_id,
        )
        return self._to_notice_response(notice, object_key, tts_status=tts_status)

    async def update_notice(
        self,
        *,
        auth: AuthContext,
        notice_id: UUID,
        payload: NoticeUpdateRequest,
    ) -> NoticeResponse:
        """Update a notice and optionally synthesize updated TTS audio."""
        actor_id = self._require_official_actor(auth)
        audio_asset_id = payload.audio_asset_id
        tts_status = "provided" if audio_asset_id is not None else "not_requested"

        if audio_asset_id is None and payload.generate_tts and (payload.title or payload.body):
            spoken_text = " ".join(part for part in (payload.title, payload.body) if part)
            hook_res = await self._tts.synthesize_for_notice(
                tenant_id=auth.tenant_id,
                actor_id=actor_id,
                text=spoken_text,
                language=payload.tts_language,
            )
            audio_asset_id = hook_res.audio_asset_id
            tts_status = hook_res.tts_status

        notice, object_key = await self._repo.update_notice_with_audit(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            notice_id=notice_id,
            payload=payload,
            resolved_audio_asset_id=audio_asset_id,
        )
        return self._to_notice_response(notice, object_key, tts_status=tts_status)

    async def archive_notice(self, *, auth: AuthContext, notice_id: UUID) -> NoticeResponse:
        """Soft-archive a notice and emit an audit log entry."""
        actor_id = self._require_official_actor(auth)
        notice = await self._repo.archive_notice_with_audit(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            notice_id=notice_id,
        )
        return self._to_notice_response(notice, object_key=None)

    async def expire_stale_notices(self, *, auth: AuthContext) -> NoticeExpireSweepResponse:
        """Archive all past-expiry published notices in caller's tenant."""
        actor_id = self._require_official_actor(auth)
        now = datetime.now(UTC)
        expired_ids = await self._repo.expire_stale_notices_with_audit(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            now=now,
        )
        return NoticeExpireSweepResponse(
            expired_count=len(expired_ids),
            expired_ids=expired_ids,
            swept_at=now,
        )

    async def list_directory(
        self,
        *,
        auth: AuthContext,
        role_type: str | None = None,
    ) -> DirectoryListResponse:
        """List Gram Panchayat representatives and public facilities."""
        rows = await self._repo.list_directory(tenant_id=auth.tenant_id, role_type=role_type)
        items = [
            DirectoryEntryResponse(
                id=entry.id,
                tenant_id=entry.tenant_id,
                name=entry.name,
                role_type=entry.role_type,
                contact=entry.contact,
                latitude=lat,
                longitude=lon,
                updated_at=entry.updated_at,
            )
            for entry, lat, lon in rows
        ]
        return DirectoryListResponse(items=items, server_time=datetime.now(UTC))

    async def list_works(
        self,
        *,
        auth: AuthContext,
        status_filter: str | None = None,
    ) -> PublicWorkListResponse:
        """List Gram Panchayat public works."""
        rows = await self._repo.list_works(tenant_id=auth.tenant_id, status_filter=status_filter)
        items = [
            PublicWorkResponse(
                id=work.id,
                tenant_id=work.tenant_id,
                title=work.title,
                status=work.status,
                budget_text=work.budget_text,
                latitude=lat,
                longitude=lon,
                updated_at=work.updated_at,
            )
            for work, lat, lon in rows
        ]
        return PublicWorkListResponse(items=items, server_time=datetime.now(UTC))

    async def get_charter(self, *, auth: AuthContext) -> CharterResponse:
        """Return Gram Panchayat citizen charter from cache or canonical default SLA table."""
        cached = await self._repo.get_latest_feed_cache(
            tenant_id=auth.tenant_id, source_type="charter"
        )
        if cached is not None and isinstance(cached.payload_json.get("services"), list):
            services = [
                CharterServiceItem.model_validate(item) for item in cached.payload_json["services"]
            ]
            return CharterResponse(
                tenant_id=auth.tenant_id,
                services=services,
                fetched_at=cached.fetched_at,
                from_cache=True,
            )
        return CharterResponse(
            tenant_id=auth.tenant_id,
            services=self._feeds.default_charter_services(),
            fetched_at=datetime.now(UTC),
            from_cache=False,
        )

    async def get_feed(
        self,
        *,
        auth: AuthContext,
        source_type: FeedSourceType,
        force_refresh: bool = False,
    ) -> FeedCacheResponse:
        """Return cached weather/mandi/portal feed or refresh via adapter when missing/stale."""
        now = datetime.now(UTC)
        cached = await self._repo.get_latest_feed_cache(
            tenant_id=auth.tenant_id, source_type=source_type
        )
        if cached is not None and not force_refresh:
            is_fallback = bool(cached.payload_json.get("is_fallback"))
            is_stale = is_fallback or (cached.expires_at is not None and cached.expires_at <= now)
            if not is_stale:
                return FeedCacheResponse(
                    tenant_id=auth.tenant_id,
                    source_type=source_type,
                    payload=cached.payload_json,
                    fetched_at=cached.fetched_at,
                    expires_at=cached.expires_at,
                    stale=False,
                    from_cache=True,
                )

        tenant = await self._repo.get_tenant_summary(auth.tenant_id)
        coords = await self._repo.get_tenant_centroid(auth.tenant_id)
        gp_name = tenant.name if tenant else "Gram Panchayat"
        district = tenant.district if tenant else "District"
        state = tenant.state if tenant else "State"

        payload, fetched_at, expires_at = await self._feeds.fetch_feed(
            source_type=source_type,
            gp_name=gp_name,
            district=district,
            state=state,
            latitude=coords[0] if coords else None,
            longitude=coords[1] if coords else None,
        )
        is_fallback = bool(payload.get("is_fallback"))
        saved = await self._repo.save_feed_cache(
            tenant_id=auth.tenant_id,
            source_type=source_type,
            payload_json=payload,
            fetched_at=fetched_at,
            expires_at=fetched_at if is_fallback else expires_at,
        )
        return FeedCacheResponse(
            tenant_id=auth.tenant_id,
            source_type=source_type,
            payload=saved.payload_json,
            fetched_at=saved.fetched_at,
            expires_at=saved.expires_at,
            stale=is_fallback,
            from_cache=False,
        )

    async def admin_refresh_feeds(
        self,
        *,
        auth: AuthContext,
        source_types: list[FeedSourceType],
    ) -> list[FeedCacheResponse]:
        """Refresh selected public feeds as an official/admin with audit logging."""
        actor_id = self._require_official_actor(auth)
        tenant = await self._repo.get_tenant_summary(auth.tenant_id)
        coords = await self._repo.get_tenant_centroid(auth.tenant_id)
        gp_name = tenant.name if tenant else "Gram Panchayat"
        district = tenant.district if tenant else "District"
        state = tenant.state if tenant else "State"

        results: list[FeedCacheResponse] = []
        for source_type in source_types:
            payload, fetched_at, expires_at = await self._feeds.fetch_feed(
                source_type=source_type,
                gp_name=gp_name,
                district=district,
                state=state,
                latitude=coords[0] if coords else None,
                longitude=coords[1] if coords else None,
            )
            is_fallback = bool(payload.get("is_fallback"))
            saved = await self._repo.save_feed_cache(
                tenant_id=auth.tenant_id,
                source_type=source_type,
                payload_json=payload,
                fetched_at=fetched_at,
                expires_at=fetched_at if is_fallback else expires_at,
                actor_id=actor_id,
            )
            results.append(
                FeedCacheResponse(
                    tenant_id=auth.tenant_id,
                    source_type=source_type,
                    payload=saved.payload_json,
                    fetched_at=saved.fetched_at,
                    expires_at=saved.expires_at,
                    stale=is_fallback,
                    from_cache=False,
                )
            )
        return results

    def _to_notice_response(
        self,
        notice: Notice,
        object_key: str | None,
        *,
        tts_status: str = "not_requested",
        lang: str | None = None,
    ) -> NoticeResponse:
        audio_url = (
            self._storage.presign_get(object_key=object_key)
            if notice.audio_asset_id is not None and object_key is not None
            else None
        )
        effective_tts = (
            "provided"
            if tts_status == "not_requested" and notice.audio_asset_id is not None
            else tts_status
        )
        preferred = (lang or "").strip().lower()
        title_en = notice.title_en or notice.title
        body_en = notice.body_en or notice.body
        resolved_title = (notice.title_hi or title_en) if preferred == "hi" else title_en
        resolved_body = (notice.body_hi or body_en) if preferred == "hi" else body_en
        return NoticeResponse(
            id=notice.id,
            tenant_id=notice.tenant_id,
            category=notice.category,
            title=resolved_title,
            body=resolved_body,
            title_en=title_en,
            title_hi=notice.title_hi,
            body_en=body_en,
            body_hi=notice.body_hi,
            audio_asset_id=notice.audio_asset_id,
            audio_url=audio_url,
            publish_at=notice.publish_at,
            expires_at=notice.expires_at,
            status=notice.status,
            tts_status=effective_tts,
            created_at=notice.created_at,
            updated_at=notice.updated_at,
        )

    def _require_official_actor(self, auth: AuthContext) -> UUID:
        if auth.user_id is None or auth.role not in OFFICIAL_ROLES:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Only Panchayat officials and admins can perform this action.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        return auth.user_id
