"""FastAPI application entrypoint and factory."""

import asyncio
import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager, suppress

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.api.v1.router import api_v1_router
from app.core.config import Settings, get_settings
from app.core.db import DatabaseManager
from app.core.errors import register_exception_handlers
from app.core.logging import configure_logging
from app.core.rate_limit import SlidingWindowRateLimiter
from app.repositories.auth_repo import (
    AuthUserRepository,
    TenantRepository,
)
from app.repositories.grievance_repo import SqlAlchemyGrievanceRepository
from app.repositories.hub_repo import SqlAlchemyHubRepository
from app.repositories.inspection_repo import SqlAlchemyInspectionRepository
from app.repositories.media_repo import SqlAlchemyMediaRepository
from app.repositories.scheme_repo import SqlAlchemySchemeRepository
from app.repositories.sql_auth_repo import (
    SqlAlchemyAuthUserRepository,
    SqlAlchemyTenantRepository,
)
from app.repositories.sync_repo import SqlAlchemySyncRepository
from app.services.ai_client import AiServiceClient
from app.services.hub_adapters import NoticeTtsSynthesizer, PublicFeedAdapter
from app.services.maintenance_worker import run_periodic_maintenance
from app.services.storage_service import ObjectStorageService
from app.services.voice_worker import process_pending_voice_grievances

logger = logging.getLogger(__name__)


def create_app(
    settings: Settings | None = None,
    *,
    tenant_repo: TenantRepository | None = None,
    user_repo: AuthUserRepository | None = None,
    sync_repo: SqlAlchemySyncRepository | None = None,
    media_repo: SqlAlchemyMediaRepository | None = None,
    storage_service: ObjectStorageService | None = None,
    hub_repo: SqlAlchemyHubRepository | None = None,
    tts_synthesizer: NoticeTtsSynthesizer | None = None,
    feed_adapter: PublicFeedAdapter | None = None,
    grievance_repo: SqlAlchemyGrievanceRepository | None = None,
    scheme_repo: SqlAlchemySchemeRepository | None = None,
    inspection_repo: SqlAlchemyInspectionRepository | None = None,
    ai_client: AiServiceClient | None = None,
) -> FastAPI:
    """Create and configure the GramSetu FastAPI application."""
    resolved_settings = settings or get_settings()
    configure_logging(resolved_settings.app_env)
    auth_rate_limiter = SlidingWindowRateLimiter(
        max_requests=resolved_settings.auth_rate_limit_max_requests,
        window_seconds=resolved_settings.auth_rate_limit_window_seconds,
    )
    db_manager = DatabaseManager(resolved_settings.database_url)
    resolved_tenant_repo = tenant_repo or SqlAlchemyTenantRepository(db_manager.session_factory)
    resolved_user_repo = user_repo or SqlAlchemyAuthUserRepository(db_manager.session_factory)
    resolved_sync_repo = sync_repo or SqlAlchemySyncRepository(db_manager.session_factory)
    resolved_media_repo = media_repo or SqlAlchemyMediaRepository(db_manager.session_factory)
    resolved_storage = storage_service or ObjectStorageService(resolved_settings)
    resolved_hub_repo = hub_repo or SqlAlchemyHubRepository(db_manager.session_factory)
    resolved_tts = tts_synthesizer or NoticeTtsSynthesizer(
        settings=resolved_settings,
        storage_service=resolved_storage,
        media_repo=resolved_media_repo,
    )
    resolved_feed_adapter = feed_adapter or PublicFeedAdapter(resolved_settings)
    resolved_grievance_repo = grievance_repo or SqlAlchemyGrievanceRepository(
        db_manager.session_factory
    )
    resolved_scheme_repo = scheme_repo or SqlAlchemySchemeRepository(db_manager.session_factory)
    resolved_inspection_repo = inspection_repo or SqlAlchemyInspectionRepository(
        db_manager.session_factory
    )
    resolved_ai_client = ai_client or AiServiceClient(resolved_settings)

    @asynccontextmanager
    async def lifespan(application: FastAPI) -> AsyncIterator[None]:
        application.state.settings = resolved_settings
        application.state.db_manager = db_manager
        application.state.tenant_repo = resolved_tenant_repo
        application.state.user_repo = resolved_user_repo
        application.state.sync_repo = resolved_sync_repo
        application.state.media_repo = resolved_media_repo
        application.state.storage_service = resolved_storage
        application.state.hub_repo = resolved_hub_repo
        application.state.tts_synthesizer = resolved_tts
        application.state.feed_adapter = resolved_feed_adapter
        application.state.grievance_repo = resolved_grievance_repo
        application.state.scheme_repo = resolved_scheme_repo
        application.state.inspection_repo = resolved_inspection_repo
        application.state.ai_client = resolved_ai_client
        application.state.auth_rate_limiter = auth_rate_limiter
        bg_task: asyncio.Task[None] | None = None
        if resolved_settings.enable_background_workers:

            async def _worker_loop() -> None:
                interval = max(5, resolved_settings.background_worker_interval_seconds)
                maint_interval = max(60, resolved_settings.feed_refresh_interval_seconds)
                last_maint_run = 0.0
                loop = asyncio.get_running_loop()
                while True:
                    try:
                        await process_pending_voice_grievances(
                            session_factory=db_manager.session_factory,
                            ai_client=resolved_ai_client,
                            storage_service=resolved_storage,
                        )
                    except Exception as exc:  # noqa: BLE001
                        logger.warning("Background voice worker iteration failed: %s", exc)
                    now_mono = loop.time()
                    if last_maint_run == 0.0 or (now_mono - last_maint_run) >= maint_interval:
                        last_maint_run = now_mono
                        try:
                            await run_periodic_maintenance(
                                settings=resolved_settings,
                                hub_repo=resolved_hub_repo,
                                media_repo=resolved_media_repo,
                                storage_service=resolved_storage,
                                feed_adapter=resolved_feed_adapter,
                            )
                        except Exception as exc:  # noqa: BLE001
                            logger.warning("Periodic maintenance sweep failed: %s", exc)
                    await asyncio.sleep(interval)

            bg_task = asyncio.create_task(_worker_loop())
        try:
            yield
        finally:
            if bg_task is not None:
                bg_task.cancel()
                with suppress(asyncio.CancelledError):
                    await bg_task
            await db_manager.dispose()

    application = FastAPI(
        title=resolved_settings.app_name,
        version=resolved_settings.app_version,
        lifespan=lifespan,
    )
    application.state.settings = resolved_settings
    application.state.db_manager = db_manager
    application.state.tenant_repo = resolved_tenant_repo
    application.state.user_repo = resolved_user_repo
    application.state.sync_repo = resolved_sync_repo
    application.state.media_repo = resolved_media_repo
    application.state.storage_service = resolved_storage
    application.state.hub_repo = resolved_hub_repo
    application.state.tts_synthesizer = resolved_tts
    application.state.feed_adapter = resolved_feed_adapter
    application.state.grievance_repo = resolved_grievance_repo
    application.state.scheme_repo = resolved_scheme_repo
    application.state.inspection_repo = resolved_inspection_repo
    application.state.ai_client = resolved_ai_client
    application.state.auth_rate_limiter = auth_rate_limiter

    application.add_middleware(
        CORSMiddleware,
        allow_origins=resolved_settings.cors_origin_list,
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )
    register_exception_handlers(application)
    application.include_router(api_v1_router, prefix=resolved_settings.api_v1_prefix)
    return application


app = create_app()
