"""Business logic for voice transcription and RAG assistant proxying."""

from fastapi import status

from app.auth.roles import ALL_ROLES, AUTHENTICATED_ROLES
from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.schemas.assistant import (
    AssistantCitationResponse,
    AssistantEscalationResponse,
    AssistantQueryRequest,
    AssistantQueryResponse,
    AssistantTranscribeRequest,
    AssistantTranscribeResponse,
)
from app.services.ai_client import AiServiceClient

_DEFAULT_ESCALATION_CONTACT = "Gram Panchayat Sachiv / Jal Jeevan Mission Helpline 1916"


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

    async def query_assistant(
        self,
        *,
        auth: AuthContext,
        payload: AssistantQueryRequest,
    ) -> AssistantQueryResponse:
        """Proxy RAG question for any valid role incl. guest; escalate safely if AI is down."""
        if auth.role not in ALL_ROLES:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Insufficient role to access assistant.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        result = await self._ai_client.query_assistant(
            query=payload.query,
            language=payload.language,
            top_k=payload.top_k,
        )
        if result is None:
            return AssistantQueryResponse(
                answer=None,
                language=payload.language,
                citations=[],
                confidence=0.0,
                escalation=AssistantEscalationResponse(
                    needed=True,
                    reason="AI assistant service is unavailable; please contact Panchayat desk.",
                    contact=_DEFAULT_ESCALATION_CONTACT,
                ),
            )
        return AssistantQueryResponse(
            answer=result.answer,
            language=result.language,
            citations=[
                AssistantCitationResponse(
                    doc_id=c.doc_id,
                    title=c.title,
                    url=c.url,
                    published_at=c.published_at,
                    verified_at=c.verified_at,
                    passage_ref=c.passage_ref,
                )
                for c in result.citations
            ],
            confidence=result.confidence,
            escalation=AssistantEscalationResponse(
                needed=result.escalation.needed,
                reason=result.escalation.reason,
                contact=result.escalation.contact,
            ),
        )
