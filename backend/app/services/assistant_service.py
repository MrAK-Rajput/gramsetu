"""Business logic for voice transcription and RAG assistant proxying."""

from fastapi import status

from app.auth.roles import AUTHENTICATED_ROLES
from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.schemas.assistant import AssistantTranscribeRequest, AssistantTranscribeResponse
from app.services.ai_client import AiServiceClient


class AssistantService:
    """Service mediating RBAC-checked assistant/speech calls with graceful AI degradation."""

    def __init__(self, *, ai_client: AiServiceClient) -> None:
        self._ai_client = ai_client

    async def transcribe(
        self,
        *,
        auth: AuthContext,
        payload: AssistantTranscribeRequest,
    ) -> AssistantTranscribeResponse:
        """Transcribe recorded audio for authenticated users (guests excluded)."""
        if auth.user_id is None or auth.role not in AUTHENTICATED_ROLES:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Guest sessions cannot invoke server speech transcription.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        result = await self._ai_client.transcribe_audio(
            audio_base64=payload.audio_base64,
            language=payload.language,
            mime=payload.mime,
        )
        if result is None:
            raise ProblemDetailError(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                title="Speech Service Unavailable",
                detail="AI speech transcription is temporarily unavailable; save audio via outbox.",
                error_type="https://gramsetu.local/problems/ai-unavailable",
            )
        return AssistantTranscribeResponse(
            text=result.text,
            language=result.language,
            confidence=result.confidence,
            provider=result.provider,
        )
