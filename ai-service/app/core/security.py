"""Internal service-to-service API key authentication dependency."""

import hmac
from typing import Annotated

from fastapi import Depends, Header, HTTPException, status

from app.core.config import AiSettings, get_ai_settings


async def verify_internal_api_key(
    settings: Annotated[AiSettings, Depends(get_ai_settings)],
    x_api_key: Annotated[str | None, Header(alias="X-API-Key")] = None,
) -> str:
    """Reject calls lacking a matching X-API-Key header using constant-time compare."""
    expected = settings.ai_service_api_key.strip()
    if not expected:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="AI_SERVICE_API_KEY is not configured.",
        )
    if x_api_key is None or not hmac.compare_digest(x_api_key, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing X-API-Key.",
        )
    return x_api_key
