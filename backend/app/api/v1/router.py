"""Top-level v1 API router."""

from fastapi import APIRouter

from app.api.v1.assistant import router as assistant_router
from app.api.v1.auth import router as auth_router
from app.api.v1.grievances import router as grievances_router
from app.api.v1.health import router as health_router
from app.api.v1.hub import router as hub_router
from app.api.v1.inspections import router as inspections_router
from app.api.v1.media import router as media_router
from app.api.v1.schemes import router as schemes_router
from app.api.v1.sync import router as sync_router
from app.api.v1.tenants import router as tenants_router

api_v1_router = APIRouter()
api_v1_router.include_router(health_router)
api_v1_router.include_router(tenants_router)
api_v1_router.include_router(auth_router)
api_v1_router.include_router(grievances_router)
api_v1_router.include_router(sync_router)
api_v1_router.include_router(media_router)
api_v1_router.include_router(hub_router)
api_v1_router.include_router(schemes_router)
api_v1_router.include_router(inspections_router)
api_v1_router.include_router(assistant_router)
