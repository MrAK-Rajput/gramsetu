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
