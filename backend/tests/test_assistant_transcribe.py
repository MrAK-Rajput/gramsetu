"""Integration tests for POST /v1/assistant/transcribe RBAC and AI outage degradation."""

import base64
from uuid import uuid4

from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.core.config import Settings
from app.main import create_app
from app.models.core import ResidentProfile, User
from app.services.ai_client import AiServiceClient, AiTranscriptionResult
from tests.conftest import GP_ALPHA_ID


class _StubSpeechAiClient(AiServiceClient):
    def __init__(self, *, available: bool = True) -> None:
        super().__init__(Settings())
        self.available = available

    async def transcribe_audio(
        self,
        *,
        audio_base64: str,
        language: str,
        mime: str = "audio/wav",
    ) -> AiTranscriptionResult | None:
        if not self.available:
            return None
        return AiTranscriptionResult(
            text="वार्ड 2 का हैंडपंप खराब है",
            language=language,
            confidence=0.91,
            provider="local_fallback",
        )


async def test_assistant_transcribe_rbac_and_offline_503_degradation(
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify resident transcribe ok, guest denied 403, invalid base64 422 & outage 503."""
    uid = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=uid,
                tenant_id=GP_ALPHA_ID,
                username="asr_res",
                pin_hash=hash_pin("4321"),
                role=Role.RESIDENT.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid,
                tenant_id=GP_ALPHA_ID,
                display_name="ASR User",
                language="hi",
            )
        )
        await session.commit()

    wav_b64 = base64.b64encode(b"RIFF\x00\x00\x00\x00WAVEfmt ").decode("ascii")
    live_app = create_app(Settings(), ai_client=_StubSpeechAiClient(available=True))
    async with AsyncClient(
        transport=ASGITransport(app=live_app), base_url="http://backend.local"
    ) as client:
        res_tok = (
            await client.post(
                "/v1/auth/login",
                json={"tenant_id": str(GP_ALPHA_ID), "username": "asr_res", "pin": "4321"},
            )
        ).json()["access_token"]
        guest_tok = (
            await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
        ).json()["access_token"]

        ok = await client.post(
            "/v1/assistant/transcribe",
            headers={"Authorization": f"Bearer {res_tok}"},
            json={"audio_base64": wav_b64, "language": "hi", "mime": "audio/wav"},
        )
        assert ok.status_code == 200
        assert ok.json()["text"] == "वार्ड 2 का हैंडपंप खराब है"

        guest_deny = await client.post(
            "/v1/assistant/transcribe",
            headers={"Authorization": f"Bearer {guest_tok}"},
            json={"audio_base64": wav_b64, "language": "hi", "mime": "audio/wav"},
        )
        assert guest_deny.status_code == 403

        bad_b64 = await client.post(
            "/v1/assistant/transcribe",
            headers={"Authorization": f"Bearer {res_tok}"},
            json={"audio_base64": "!!!not-base64!!!", "language": "hi", "mime": "audio/wav"},
        )
        assert bad_b64.status_code == 422

    down_app = create_app(Settings(), ai_client=_StubSpeechAiClient(available=False))
    async with AsyncClient(
        transport=ASGITransport(app=down_app), base_url="http://backend.local"
    ) as client:
        res_tok = (
            await client.post(
                "/v1/auth/login",
                json={"tenant_id": str(GP_ALPHA_ID), "username": "asr_res", "pin": "4321"},
            )
        ).json()["access_token"]
        outage = await client.post(
            "/v1/assistant/transcribe",
            headers={"Authorization": f"Bearer {res_tok}"},
            json={"audio_base64": wav_b64, "language": "hi", "mime": "audio/wav"},
        )
        assert outage.status_code == 503
