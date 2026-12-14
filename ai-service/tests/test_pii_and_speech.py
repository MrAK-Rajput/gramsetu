"""Tests for PII scrubber accuracy and SpeechProvider WAV/ASR/NMT adapters."""

import base64

from httpx import ASGITransport, AsyncClient

from app.core.config import AiSettings
from app.main import create_ai_app
from app.pii.scrubber import scrub_pii


def test_pii_scrubber_masks_indian_pii_while_preserving_civic_issue() -> None:
    """Scrub mobile, Aadhaar, PAN, email, name & address cleanly in Hindi + English."""
    raw = (
        "Name: Sita Devi, पता: वार्ड 2 मकान नं 14, Phone +91 9876543210, "
        "Aadhaar 4123 5678 9012, PAN ABCDE1234F, email sita@example.in — "
        "हैंडपंप तीन दिन से खराब है।"
    )
    res = scrub_pii(raw)
    assert "9876543210" not in res.scrubbed_text
    assert "4123 5678 9012" not in res.scrubbed_text
    assert "ABCDE1234F" not in res.scrubbed_text
    assert "sita@example.in" not in res.scrubbed_text
    assert "Sita Devi" not in res.scrubbed_text
    assert "हैंडपंप तीन दिन से खराब है।" in res.scrubbed_text
    assert res.redacted_count >= 5


async def test_speech_synthesize_transcribe_and_pii_scrubbed_translate() -> None:
    """Verify WAV synthesis header, ASR fallback & NMT PII scrubbing."""
    app = create_ai_app(AiSettings(ai_service_api_key="test-key", speech_provider="local_fallback"))
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://ai.local") as client:
        tts_resp = await client.post(
            "/v1/speech/synthesize",
            headers={"X-API-Key": "test-key"},
            json={"text": "ग्राम सभा बैठक कल सुबह 10 बजे होगी", "language": "hi"},
        )
        assert tts_resp.status_code == 200
        tts = tts_resp.json()
        assert tts["mime"] == "audio/wav"
        raw_wav = base64.b64decode(tts["audio_base64"])
        assert raw_wav[:4] == b"RIFF"
        assert raw_wav[8:12] == b"WAVE"

        asr_resp = await client.post(
            "/v1/speech/transcribe",
            headers={"X-API-Key": "test-key"},
            json={
                "audio_base64": tts["audio_base64"],
                "language": "hi",
                "mime": "audio/wav",
            },
        )
        assert asr_resp.status_code == 200
        assert asr_resp.json()["language"] == "hi"
        assert asr_resp.json()["text"]

        nmt_resp = await client.post(
            "/v1/speech/translate",
            headers={"X-API-Key": "test-key"},
            json={
                "text": "Call +91 9812345678 regarding Ward 2 water pipeline leak",
                "source_language": "en",
                "target_language": "hi",
            },
        )
        assert nmt_resp.status_code == 200
        nmt = nmt_resp.json()
        assert "9812345678" not in nmt["translated_text"]
        assert nmt["pii_redacted_count"] == 1


async def test_gemini_speech_tts_asr_and_scrubbed_translate(monkeypatch: object) -> None:
    """Verify Google Gemini TTS WAV wrapping, Audio ASR Part.from_bytes & scrubbed NMT."""
    from types import SimpleNamespace

    import pytest

    mp = pytest.MonkeyPatch()
    captured_models: list[str] = []
    captured_contents: list[object] = []

    class _FakeAsyncModels:
        async def generate_content(
            self,
            *,
            model: str,
            contents: object,
            config: object,
        ) -> SimpleNamespace:
            captured_models.append(model)
            captured_contents.append(contents)
            if "tts" in model:
                # Return raw L16 PCM bytes (without RIFF header) to test auto-WAV wrapping
                return SimpleNamespace(
                    parts=[SimpleNamespace(inline_data=SimpleNamespace(data=b"\x00\x01" * 160))]
                )
            if isinstance(contents, list):
                return SimpleNamespace(
                    text='{"text": "वार्ड 2 का नल खराब है", "detected_language": "hi"}'
                )
            return SimpleNamespace(
                text='{"translated_text": "वार्ड 2 की पाइपलाइन लीकेज के लिए [REDACTED_PHONE]"}'
            )

    class _FakeClient:
        def __init__(self, *, api_key: str) -> None:
            assert api_key == "fake-gemini-speech-key"
            self.aio = SimpleNamespace(models=_FakeAsyncModels())

    mp.setattr("app.asr_tts.provider.genai.Client", _FakeClient)
    try:
        app = create_ai_app(
            AiSettings(
                ai_service_api_key="test-key",
                speech_provider="gemini",
                llm_api_key="fake-gemini-speech-key",
            )
        )
        transport = ASGITransport(app=app)
        async with AsyncClient(transport=transport, base_url="http://ai.local") as client:
            tts = (
                await client.post(
                    "/v1/speech/synthesize",
                    headers={"X-API-Key": "test-key"},
                    json={"text": "नमस्ते ग्राम सभा", "language": "hi"},
                )
            ).json()
            assert tts["provider"] == "gemini"
            wav_bytes = base64.b64decode(tts["audio_base64"])
            assert wav_bytes[:4] == b"RIFF"
            assert wav_bytes[8:12] == b"WAVE"

            asr = (
                await client.post(
                    "/v1/speech/transcribe",
                    headers={"X-API-Key": "test-key"},
                    json={
                        "audio_base64": tts["audio_base64"],
                        "language": "hi",
                        "mime": "audio/wav",
                    },
                )
            ).json()
            assert asr["provider"] == "gemini"
            assert "नल खराब" in asr["text"]

            nmt = (
                await client.post(
                    "/v1/speech/translate",
                    headers={"X-API-Key": "test-key"},
                    json={
                        "text": "Call 9812345678 for Ward 2 pipeline leak",
                        "source_language": "en",
                        "target_language": "hi",
                    },
                )
            ).json()
            assert nmt["provider"] == "gemini"
            assert nmt["pii_redacted_count"] == 1
            assert "9812345678" not in str(captured_contents[-1])
            assert "[REDACTED_PHONE]" in str(captured_contents[-1])
    finally:
        mp.undo()
