"""PostgreSQL repository for persisting MediaAsset metadata."""

from uuid import UUID, uuid4

from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.models.core import MediaAsset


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
