"""Assistant & speech transcription API routes."""

from typing import Annotated

from fastapi import APIRouter, Depends, Request

from app.auth.dependencies import require_roles
from app.auth.roles import ALL_ROLES, AUTHENTICATED_ROLES
from app.auth.schemas import AuthContext
from app.schemas.assistant import (
    AssistantQueryRequest,
    AssistantQueryResponse,
    AssistantTranscribeRequest,
    AssistantTranscribeResponse,
)
from app.services.assistant_service import AssistantService

router = APIRouter(prefix="/assistant", tags=["assistant"])


def get_assistant_service(request: Request) -> AssistantService:
    """Resolve AssistantService backed by application AiServiceClient."""
    return AssistantService(ai_client=request.app.state.ai_client)


@router.post("/transcribe", response_model=AssistantTranscribeResponse)
async def transcribe_voice_note(
    payload: AssistantTranscribeRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*AUTHENTICATED_ROLES))],
    service: Annotated[AssistantService, Depends(get_assistant_service)],
) -> AssistantTranscribeResponse:
    """Transcribe recorded audio (2 GB cloud fallback) for authenticated residents+."""
    return await service.transcribe(auth=auth, payload=payload)


@router.post("/query", response_model=AssistantQueryResponse)
async def query_assistant(
    payload: AssistantQueryRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[AssistantService, Depends(get_assistant_service)],
) -> AssistantQueryResponse:
    """Answer grounded Water & Sanitation queries with citations or safe escalation."""
    return await service.query_assistant(auth=auth, payload=payload)
