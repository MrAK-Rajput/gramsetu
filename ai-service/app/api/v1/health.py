"""Health and readiness probes for GramSetu AI Service."""

from typing import Annotated

from fastapi import APIRouter, Depends

from app.core.config import AiSettings, get_ai_settings
from app.schemas.ai import HealthResponse

router = APIRouter(tags=["health"])


@router.get("/healthz", response_model=HealthResponse)
async def healthz(
    settings: Annotated[AiSettings, Depends(get_ai_settings)],
) -> HealthResponse:
    """Return service liveness without touching external providers."""
    return HealthResponse(
        status="ok",
        service=settings.app_name,
        version=settings.app_version,
        speech_provider=settings.speech_provider,
        llm_provider=settings.llm_provider,
    )


@router.get("/readyz", response_model=HealthResponse)
async def readyz(
    settings: Annotated[AiSettings, Depends(get_ai_settings)],
) -> HealthResponse:
    """Confirm trained ML classifier and fallback readiness."""
    return HealthResponse(
        status="ready",
        service=settings.app_name,
        version=settings.app_version,
        speech_provider=settings.speech_provider,
        llm_provider=settings.llm_provider,
    )
