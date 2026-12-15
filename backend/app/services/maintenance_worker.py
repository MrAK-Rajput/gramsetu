"""Periodic background maintenance for stale notices, public feeds, and orphaned media."""

import asyncio
import logging
from contextlib import suppress
from datetime import UTC, datetime

from app.core.config import Settings, get_settings
from app.core.db import DatabaseManager
from app.core.logging import configure_logging
from app.repositories.hub_repo import SqlAlchemyHubRepository
from app.repositories.media_repo import SqlAlchemyMediaRepository
from app.schemas.hub import FeedSourceType
from app.services.ai_client import AiServiceClient
from app.services.hub_adapters import PublicFeedAdapter
from app.services.storage_service import ObjectStorageService
from app.services.voice_worker import process_pending_voice_grievances

logger = logging.getLogger(__name__)


async def run_periodic_maintenance(
    *,
    settings: Settings,
    hub_repo: SqlAlchemyHubRepository,
    media_repo: SqlAlchemyMediaRepository,
    storage_service: ObjectStorageService,
    feed_adapter: PublicFeedAdapter,
) -> dict[str, int]:
    """Run notice expiry, stale weather/mandi feed refresh, and orphan media TTL cleanup."""
    now = datetime.now(UTC)
    tenant_ids = await hub_repo.list_active_tenant_ids()
    expired_notices = 0
    refreshed_feeds = 0
    deleted_media = 0

    for tenant_id in tenant_ids:
        expired_ids = await hub_repo.expire_stale_notices_with_audit(
            tenant_id=tenant_id,
            actor_id=None,
            now=now,
        )
        expired_notices += len(expired_ids)

        deleted_ids, _ = await media_repo.cleanup_orphaned_media(
            tenant_id=tenant_id,
            actor_id=None,
            storage_service=storage_service,
            ttl_hours=settings.media_orphan_max_age_hours,
        )
        deleted_media += len(deleted_ids)

        tenant = await hub_repo.get_tenant_summary(tenant_id)
        if tenant is None:
            continue
        coords = await hub_repo.get_tenant_centroid(tenant_id)
        for source_type in ("weather", "mandi"):
            source: FeedSourceType = source_type
            cached = await hub_repo.get_latest_feed_cache(
                tenant_id=tenant_id, source_type=source
            )
            needs_refresh = (
                cached is None
                or bool(cached.payload_json.get("is_fallback"))
                or (cached.expires_at is not None and cached.expires_at <= now)
            )
            if not needs_refresh:
                continue
            payload, fetched_at, expires_at = await feed_adapter.fetch_feed(
                source_type=source,
                gp_name=tenant.name,
                district=tenant.district,
                state=tenant.state,
                latitude=coords[0] if coords else None,
                longitude=coords[1] if coords else None,
            )
            is_fallback = bool(payload.get("is_fallback"))
            if is_fallback and cached is not None:
                continue
            await hub_repo.save_feed_cache(
                tenant_id=tenant_id,
                source_type=source,
                payload_json=payload,
                fetched_at=fetched_at,
                expires_at=fetched_at if is_fallback else expires_at,
                actor_id=None,
            )
            refreshed_feeds += 1

    if expired_notices or refreshed_feeds or deleted_media:
        logger.info(
            "Maintenance sweep complete: expired_notices=%d refreshed_feeds=%d deleted_media=%d",
            expired_notices,
            refreshed_feeds,
            deleted_media,
        )
    return {
        "expired_notices": expired_notices,
        "refreshed_feeds": refreshed_feeds,
        "deleted_media": deleted_media,
    }


async def _run_worker_forever() -> None:
    """Standalone background loop for voice transcription, feed refresh, and media/notice TTLs."""
    settings = get_settings()
    configure_logging(settings.app_env)
    db_manager = DatabaseManager(settings.database_url)
    hub_repo = SqlAlchemyHubRepository(db_manager.session_factory)
    media_repo = SqlAlchemyMediaRepository(db_manager.session_factory)
    storage = ObjectStorageService(settings)
    ai_client = AiServiceClient(settings)
    feed_adapter = PublicFeedAdapter(settings)

    interval = max(5, settings.background_worker_interval_seconds)
    maint_interval = max(60, settings.feed_refresh_interval_seconds)
    last_maint = 0.0
    loop = asyncio.get_running_loop()
    try:
        while True:
            try:
                await process_pending_voice_grievances(
                    session_factory=db_manager.session_factory,
                    ai_client=ai_client,
                    storage_service=storage,
                )
            except Exception as exc:  # noqa: BLE001
                logger.warning("Voice worker iteration failed: %s", exc)
            now_mono = loop.time()
            if last_maint == 0.0 or (now_mono - last_maint) >= maint_interval:
                last_maint = now_mono
                try:
                    await run_periodic_maintenance(
                        settings=settings,
                        hub_repo=hub_repo,
                        media_repo=media_repo,
                        storage_service=storage,
                        feed_adapter=feed_adapter,
                    )
                except Exception as exc:  # noqa: BLE001
                    logger.warning("Periodic maintenance sweep failed: %s", exc)
            await asyncio.sleep(interval)
    finally:
        await db_manager.dispose()


if __name__ == "__main__":
    with suppress(KeyboardInterrupt):
        asyncio.run(_run_worker_forever())
