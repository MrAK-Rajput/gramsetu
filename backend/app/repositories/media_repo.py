"""PostgreSQL repository for persisting MediaAsset metadata and TTL orphan cleanup."""

from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.models.core import AuditLog, Grievance, InspectionReport, MediaAsset, Notice
from app.services.storage_service import ObjectStorageService


class SqlAlchemyMediaRepository:
    """Async repository storing tenant-scoped MediaAsset records."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    async def create_media_asset(
        self,
        *,
        asset_id: UUID | None = None,
        tenant_id: UUID,
        owner_id: UUID,
        object_key: str,
        mime: str,
        size_bytes: int,
        checksum: str,
    ) -> MediaAsset:
        """Persist a new MediaAsset metadata row."""
        resolved_id = asset_id or uuid4()
        async with self._session_factory() as session:
            asset = MediaAsset(
                id=resolved_id,
                tenant_id=tenant_id,
                owner_id=owner_id,
                object_key=object_key,
                mime=mime,
                size_bytes=size_bytes,
                checksum=checksum,
            )
            session.add(asset)
            await session.commit()
            await session.refresh(asset)
            return asset

    async def cleanup_orphaned_media(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID | None,
        storage_service: ObjectStorageService,
        ttl_hours: int = 24,
    ) -> tuple[list[UUID], datetime]:
        """Delete unreferenced MediaAsset rows older than TTL and remove storage objects."""
        now = datetime.now(UTC)
        cutoff = now - timedelta(hours=ttl_hours)
        async with self._session_factory() as session:
            candidates = (
                await session.scalars(
                    select(MediaAsset).where(
                        MediaAsset.tenant_id == tenant_id,
                        MediaAsset.created_at <= cutoff,
                    )
                )
            ).all()
            if not candidates:
                return [], cutoff

            referenced_ids: set[str] = set()
            grievance_refs = (
                await session.execute(
                    select(Grievance.audio_asset_id, Grievance.media_asset_ids).where(
                        Grievance.tenant_id == tenant_id,
                    )
                )
            ).all()
            for audio_uid, media_list in grievance_refs:
                if audio_uid is not None:
                    referenced_ids.add(str(audio_uid))
                for raw_id in media_list or ():
                    referenced_ids.add(str(raw_id))

            notice_refs = (
                await session.scalars(
                    select(Notice.audio_asset_id).where(
                        Notice.tenant_id == tenant_id,
                        Notice.audio_asset_id.is_not(None),
                    )
                )
            ).all()
            referenced_ids.update(str(uid) for uid in notice_refs if uid is not None)

            report_assets = (
                await session.scalars(
                    select(InspectionReport.evidence_asset_ids).where(
                        InspectionReport.tenant_id == tenant_id
                    )
                )
            ).all()
            for asset_list in report_assets:
                for raw_id in asset_list:
                    referenced_ids.add(str(raw_id))

            deleted_ids: list[UUID] = []
            for asset in candidates:
                if str(asset.id) in referenced_ids:
                    continue
                await storage_service.delete_object(object_key=asset.object_key)
                deleted_ids.append(asset.id)
                await session.delete(asset)

            session.add(
                AuditLog(
                    tenant_id=tenant_id,
                    actor_id=actor_id,
                    action="media_orphans_cleaned",
                    entity_type="media_asset",
                    entity_id=tenant_id,
                    before_json=None,
                    after_json={
                        "ttl_hours": ttl_hours,
                        "deleted_count": len(deleted_ids),
                        "deleted_ids": [str(uid) for uid in deleted_ids],
                    },
                )
            )
            await session.commit()
            return deleted_ids, cutoff
