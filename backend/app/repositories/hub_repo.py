"""PostgreSQL + PostGIS repository for Panchayat hub resources and audit logs."""

from datetime import UTC, datetime
from typing import Any
from uuid import UUID, uuid4

from fastapi import status
from geoalchemy2 import Geometry
from sqlalchemy import and_, cast, func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.errors import ProblemDetailError
from app.models.core import (
    AuditLog,
    DirectoryEntry,
    GramPanchayat,
    MediaAsset,
    Notice,
    PublicFeedCache,
    PublicWork,
)
from app.schemas.hub import NoticeCreateRequest, NoticeUpdateRequest


def _notice_snapshot(notice: Notice) -> dict[str, Any]:
    return {
        "id": str(notice.id),
        "tenant_id": str(notice.tenant_id),
        "category": notice.category,
        "title": notice.title,
        "body": notice.body,
        "audio_asset_id": str(notice.audio_asset_id) if notice.audio_asset_id else None,
        "publish_at": notice.publish_at.isoformat(),
        "expires_at": notice.expires_at.isoformat() if notice.expires_at else None,
        "status": notice.status,
    }


class SqlAlchemyHubRepository:
    """Async repository backing Panchayat notices, directory, works, feeds, and audit trails."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    async def get_tenant_summary(self, tenant_id: UUID) -> GramPanchayat | None:
        """Look up GramPanchayat metadata for adapter context."""
        async with self._session_factory() as session:
            stmt = select(GramPanchayat).where(GramPanchayat.id == tenant_id)
            return (await session.execute(stmt)).scalar_one_or_none()

    async def list_active_tenant_ids(self) -> list[UUID]:
        """List active GramPanchayat IDs for background maintenance sweeps."""
        async with self._session_factory() as session:
            stmt = select(GramPanchayat.id).where(GramPanchayat.is_active.is_(True))
            return list((await session.scalars(stmt)).all())

    async def get_tenant_centroid(self, tenant_id: UUID) -> tuple[float, float] | None:
        """Return `(latitude, longitude)` centroid from PostGIS `geo_boundary` if present."""
        async with self._session_factory() as session:
            geom = cast(GramPanchayat.geo_boundary, Geometry)
            centroid = func.ST_Centroid(geom)
            stmt = select(func.ST_Y(centroid), func.ST_X(centroid)).where(
                GramPanchayat.id == tenant_id,
                GramPanchayat.geo_boundary.is_not(None),
            )
            row = (await session.execute(stmt)).first()
            if row is None or row[0] is None or row[1] is None:
                return None
            return float(row[0]), float(row[1])

    async def list_active_notices(
        self,
        *,
        tenant_id: UUID,
        now: datetime,
        category: str | None = None,
    ) -> list[tuple[Notice, str | None]]:
        """List published, non-expired notices scoped strictly to tenant_id."""
        async with self._session_factory() as session:
            stmt = (
                select(Notice, MediaAsset.object_key)
                .outerjoin(MediaAsset, Notice.audio_asset_id == MediaAsset.id)
                .where(
                    Notice.tenant_id == tenant_id,
                    Notice.status == "published",
                    Notice.publish_at <= now,
                    or_(Notice.expires_at.is_(None), Notice.expires_at > now),
                )
            )
            if category is not None:
                stmt = stmt.where(Notice.category == category.strip().lower())
            stmt = stmt.order_by(Notice.publish_at.desc(), Notice.updated_at.desc())
            rows = (await session.execute(stmt)).all()
            return [(row[0], row[1]) for row in rows]

    async def get_active_notice(
        self,
        *,
        tenant_id: UUID,
        notice_id: UUID,
        now: datetime,
    ) -> tuple[Notice, str | None] | None:
        """Fetch one published, non-expired notice scoped to tenant_id."""
        async with self._session_factory() as session:
            stmt = (
                select(Notice, MediaAsset.object_key)
                .outerjoin(MediaAsset, Notice.audio_asset_id == MediaAsset.id)
                .where(
                    Notice.id == notice_id,
                    Notice.tenant_id == tenant_id,
                    Notice.status == "published",
                    Notice.publish_at <= now,
                    or_(Notice.expires_at.is_(None), Notice.expires_at > now),
                )
            )
            row = (await session.execute(stmt)).one_or_none()
            return (row[0], row[1]) if row is not None else None

    async def create_notice_with_audit(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        payload: NoticeCreateRequest,
        resolved_audio_asset_id: UUID | None,
    ) -> tuple[Notice, str | None]:
        """Insert a published notice and append an immutable audit_log row atomically."""
        now = datetime.now(UTC)
        publish_at = payload.publish_at or now
        notice_id = uuid4()

        async with self._session_factory() as session:
            audio_object_key: str | None = None
            if resolved_audio_asset_id is not None:
                audio_object_key = await self._assert_media_in_tenant(
                    session, asset_id=resolved_audio_asset_id, tenant_id=tenant_id
                )

            notice = Notice(
                id=notice_id,
                tenant_id=tenant_id,
                category=payload.category.strip().lower(),
                title=payload.title.strip(),
                title_en=(payload.title_en.strip() if payload.title_en else payload.title.strip()),
                title_hi=payload.title_hi.strip() if payload.title_hi else None,
                body=payload.body.strip(),
                body_en=(payload.body_en.strip() if payload.body_en else payload.body.strip()),
                body_hi=payload.body_hi.strip() if payload.body_hi else None,
                audio_asset_id=resolved_audio_asset_id,
                publish_at=publish_at,
                expires_at=payload.expires_at,
                status="published",
                created_at=now,
                updated_at=now,
            )
            audit = AuditLog(
                id=uuid4(),
                tenant_id=tenant_id,
                actor_id=actor_id,
                action="notice.create",
                entity_type="notice",
                entity_id=notice_id,
                before_json=None,
                after_json=_notice_snapshot(notice),
                created_at=now,
            )
            session.add_all([notice, audit])
            await session.commit()
            await session.refresh(notice)
            return notice, audio_object_key

    async def update_notice_with_audit(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        notice_id: UUID,
        payload: NoticeUpdateRequest,
        resolved_audio_asset_id: UUID | None,
    ) -> tuple[Notice, str | None]:
        """Update an existing tenant notice and record before/after snapshots in audit_log."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            notice = (
                await session.execute(
                    select(Notice).where(Notice.id == notice_id, Notice.tenant_id == tenant_id)
                )
            ).scalar_one_or_none()
            if notice is None:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Notice Not Found",
                    detail="Notice was not found in this Gram Panchayat.",
                    error_type="https://gramsetu.local/problems/notice-not-found",
                )

            before = _notice_snapshot(notice)
            if payload.category is not None:
                notice.category = payload.category.strip().lower()
            if payload.title is not None:
                notice.title = payload.title.strip()
                if payload.title_en is None:
                    notice.title_en = payload.title.strip()
            if payload.title_en is not None:
                notice.title_en = payload.title_en.strip()
            if payload.title_hi is not None:
                notice.title_hi = payload.title_hi.strip()
            if payload.body is not None:
                notice.body = payload.body.strip()
                if payload.body_en is None:
                    notice.body_en = payload.body.strip()
            if payload.body_en is not None:
                notice.body_en = payload.body_en.strip()
            if payload.body_hi is not None:
                notice.body_hi = payload.body_hi.strip()
            if payload.publish_at is not None:
                notice.publish_at = payload.publish_at
            if payload.expires_at is not None:
                notice.expires_at = payload.expires_at
            if payload.status is not None:
                notice.status = payload.status
            if resolved_audio_asset_id is not None:
                await self._assert_media_in_tenant(
                    session, asset_id=resolved_audio_asset_id, tenant_id=tenant_id
                )
                notice.audio_asset_id = resolved_audio_asset_id

            if notice.expires_at is not None and notice.expires_at <= notice.publish_at:
                raise ProblemDetailError(
                    status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                    title="Invalid Notice Window",
                    detail="expires_at must be later than publish_at.",
                    error_type="https://gramsetu.local/problems/invalid-notice-window",
                )

            notice.updated_at = now
            after = _notice_snapshot(notice)
            session.add(
                AuditLog(
                    id=uuid4(),
                    tenant_id=tenant_id,
                    actor_id=actor_id,
                    action="notice.update",
                    entity_type="notice",
                    entity_id=notice.id,
                    before_json=before,
                    after_json=after,
                    created_at=now,
                )
            )
            await session.commit()
            await session.refresh(notice)
            audio_key = (
                await self._get_media_object_key(session, notice.audio_asset_id)
                if notice.audio_asset_id is not None
                else None
            )
            return notice, audio_key

    async def archive_notice_with_audit(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        notice_id: UUID,
    ) -> Notice:
        """Soft-archive a notice so delta sync clients receive a tombstone."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            notice = (
                await session.execute(
                    select(Notice).where(Notice.id == notice_id, Notice.tenant_id == tenant_id)
                )
            ).scalar_one_or_none()
            if notice is None:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Notice Not Found",
                    detail="Notice was not found in this Gram Panchayat.",
                    error_type="https://gramsetu.local/problems/notice-not-found",
                )
            before = _notice_snapshot(notice)
            notice.status = "archived"
            notice.updated_at = now
            session.add(
                AuditLog(
                    id=uuid4(),
                    tenant_id=tenant_id,
                    actor_id=actor_id,
                    action="notice.archive",
                    entity_type="notice",
                    entity_id=notice.id,
                    before_json=before,
                    after_json=_notice_snapshot(notice),
                    created_at=now,
                )
            )
            await session.commit()
            await session.refresh(notice)
            return notice

    async def expire_stale_notices_with_audit(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID | None,
        now: datetime,
    ) -> list[UUID]:
        """Transition expired published notices to status='expired' and audit-log each sweep."""
        async with self._session_factory() as session:
            stmt = select(Notice).where(
                and_(
                    Notice.tenant_id == tenant_id,
                    Notice.status == "published",
                    Notice.expires_at.is_not(None),
                    Notice.expires_at <= now,
                )
            )
            stale_notices = list((await session.execute(stmt)).scalars().all())
            expired_ids: list[UUID] = []
            for notice in stale_notices:
                before = _notice_snapshot(notice)
                notice.status = "expired"
                notice.updated_at = now
                expired_ids.append(notice.id)
                session.add(
                    AuditLog(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        actor_id=actor_id,
                        action="notice.expire_sweep",
                        entity_type="notice",
                        entity_id=notice.id,
                        before_json=before,
                        after_json=_notice_snapshot(notice),
                        created_at=now,
                    )
                )
            await session.commit()
            return expired_ids

    async def list_directory(
        self,
        *,
        tenant_id: UUID,
        role_type: str | None = None,
    ) -> list[tuple[DirectoryEntry, float | None, float | None]]:
        """List directory entries with extracted PostGIS latitude/longitude."""
        async with self._session_factory() as session:
            geom = cast(DirectoryEntry.location, Geometry)
            stmt = select(
                DirectoryEntry,
                func.ST_Y(geom),
                func.ST_X(geom),
            ).where(DirectoryEntry.tenant_id == tenant_id)
            if role_type is not None:
                stmt = stmt.where(DirectoryEntry.role_type == role_type.strip().lower())
            stmt = stmt.order_by(DirectoryEntry.role_type.asc(), DirectoryEntry.name.asc())
            rows = (await session.execute(stmt)).all()
            return [
                (
                    row[0],
                    float(row[1]) if row[1] is not None else None,
                    float(row[2]) if row[2] is not None else None,
                )
                for row in rows
            ]

    async def list_works(
        self,
        *,
        tenant_id: UUID,
        status_filter: str | None = None,
    ) -> list[tuple[PublicWork, float | None, float | None]]:
        """List public works with extracted PostGIS coordinates."""
        async with self._session_factory() as session:
            geom = cast(PublicWork.location, Geometry)
            stmt = select(
                PublicWork,
                func.ST_Y(geom),
                func.ST_X(geom),
            ).where(PublicWork.tenant_id == tenant_id)
            if status_filter is not None:
                stmt = stmt.where(PublicWork.status == status_filter.strip().lower())
            stmt = stmt.order_by(PublicWork.updated_at.desc(), PublicWork.title.asc())
            rows = (await session.execute(stmt)).all()
            return [
                (
                    row[0],
                    float(row[1]) if row[1] is not None else None,
                    float(row[2]) if row[2] is not None else None,
                )
                for row in rows
            ]

    async def get_latest_feed_cache(
        self,
        *,
        tenant_id: UUID,
        source_type: str,
    ) -> PublicFeedCache | None:
        """Fetch latest cached public dataset row for tenant_id and source_type."""
        async with self._session_factory() as session:
            stmt = (
                select(PublicFeedCache)
                .where(
                    PublicFeedCache.tenant_id == tenant_id,
                    PublicFeedCache.source_type == source_type,
                )
                .order_by(PublicFeedCache.fetched_at.desc())
                .limit(1)
            )
            return (await session.execute(stmt)).scalar_one_or_none()

    async def save_feed_cache(
        self,
        *,
        tenant_id: UUID,
        source_type: str,
        payload_json: dict[str, Any],
        fetched_at: datetime,
        expires_at: datetime | None,
        actor_id: UUID | None = None,
    ) -> PublicFeedCache:
        """Persist a refreshed public dataset cache entry and optionally audit-log it."""
        async with self._session_factory() as session:
            row = PublicFeedCache(
                id=uuid4(),
                tenant_id=tenant_id,
                source_type=source_type,
                payload_json=payload_json,
                fetched_at=fetched_at,
                expires_at=expires_at,
            )
            session.add(row)
            if actor_id is not None:
                session.add(
                    AuditLog(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        actor_id=actor_id,
                        action="feed.refresh",
                        entity_type="public_feed_cache",
                        entity_id=row.id,
                        before_json=None,
                        after_json={
                            "source_type": source_type,
                            "fetched_at": fetched_at.isoformat(),
                        },
                        created_at=fetched_at,
                    )
                )
            await session.commit()
            await session.refresh(row)
            return row

    async def _assert_media_in_tenant(
        self,
        session: AsyncSession,
        *,
        asset_id: UUID,
        tenant_id: UUID,
    ) -> str:
        stmt = select(MediaAsset).where(MediaAsset.id == asset_id)
        asset = (await session.execute(stmt)).scalar_one_or_none()
        if asset is None or asset.tenant_id != tenant_id:
            raise ProblemDetailError(
                status_code=status.HTTP_404_NOT_FOUND,
                title="Media Asset Not Found",
                detail="Referenced audio_asset_id does not exist in this Gram Panchayat.",
                error_type="https://gramsetu.local/problems/media-not-found",
            )
        return asset.object_key

    async def _get_media_object_key(
        self,
        session: AsyncSession,
        asset_id: UUID,
    ) -> str | None:
        return (
            await session.execute(select(MediaAsset.object_key).where(MediaAsset.id == asset_id))
        ).scalar_one_or_none()
