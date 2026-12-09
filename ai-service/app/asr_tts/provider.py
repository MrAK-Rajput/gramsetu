"""SpeechProvider abstraction with BHASHINI Dhruva adapter and local WAV/transcript fallback."""

import base64
import io
import logging
import math
import struct
import wave
from dataclasses import dataclass

import httpx

from app.core.config import AiSettings
from app.pii.scrubber import scrub_pii

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class SynthesisResult:
    """Synthesized speech payload matching backend NoticeTtsSynthesizer contract."""

    audio_base64: str
    mime: str
    provider: str


@dataclass(frozen=True)
class TranscriptionResult:
    """ASR transcript result in requested language."""

    text: str
    language: str
    confidence: float
    provider: str


@dataclass(frozen=True)
class TranslationResult:
    """NMT translated text after PII scrubbing."""

    translated_text: str
    source_language: str
    target_language: str
    provider: str
    pii_redacted_count: int


def _synthesize_tone_wav_base64(text: str) -> str:
    """Generate a compact valid 16-kHz mono PCM WAV envelope proportional to text length."""
    sample_rate = 16000
    duration_sec = max(0.35, min(1.5, 0.2 + 0.015 * len(text.strip())))
    num_samples = int(sample_rate * duration_sec)
    freq = 440.0 if text.isascii() else 520.0
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        frames = bytearray()
        for i in range(num_samples):
            env = min(1.0, i / 400.0, (num_samples - i) / 400.0)
            sample = int(4500.0 * env * math.sin(2.0 * math.pi * freq * (i / sample_rate)))
            frames.extend(struct.pack("<h", sample))
        wf.writeframes(bytes(frames))
    return base64.b64encode(buf.getvalue()).decode("ascii")


class SpeechProvider:
    """Unified BHASHINI + interim local speech adapter."""

    def __init__(self, settings: AiSettings) -> None:
        self._settings = settings

    async def synthesize(self, *, text: str, language: str) -> SynthesisResult:
        """Synthesize speech audio (BHASHINI TTS when configured, else valid local WAV)."""
        if self._bhashini_enabled():
            try:
                audio_b64 = await self._bhashini_tts(text=text, language=language)
                return SynthesisResult(
                    audio_base64=audio_b64, mime="audio/wav", provider="bhashini"
                )
            except (httpx.HTTPError, KeyError, ValueError) as exc:
                logger.warning("BHASHINI TTS unavailable; falling back locally: %s", exc)

        return SynthesisResult(
            audio_base64=_synthesize_tone_wav_base64(text),
            mime="audio/wav",
            provider="local_fallback",
        )

    async def transcribe(
        self,
        *,
        audio_base64: str,
        language: str,
        mime: str = "audio/wav",
    ) -> TranscriptionResult:
        """Transcribe recorded audio (BHASHINI ASR when configured, else offline placeholder)."""
        try:
            raw_bytes = base64.b64decode(audio_base64, validate=True)
        except ValueError as exc:
            raise ValueError("Invalid base64 audio payload") from exc
        if not raw_bytes:
            raise ValueError("Audio payload cannot be empty")

        if self._bhashini_enabled():
            try:
                transcript = await self._bhashini_asr(
                    audio_base64=audio_base64, language=language, mime=mime
                )
                return TranscriptionResult(
                    text=transcript,
                    language=language,
                    confidence=0.90,
                    provider="bhashini",
                )
            except (httpx.HTTPError, KeyError, ValueError) as exc:
                logger.warning("BHASHINI ASR unavailable; falling back locally: %s", exc)

        fallback_text = (
            "ऑफ़लाइन रिकॉर्ड किया गया वॉयस संदेश प्राप्त हुआ (स्थानीय फ़ॉलबैक)"
            if language.lower().startswith("hi")
            else "Recorded offline voice note captured (local fallback transcript)"
        )
        return TranscriptionResult(
            text=fallback_text,
            language=language,
            confidence=0.50,
            provider="local_fallback",
        )

    async def translate(
        self,
        *,
        text: str,
        source_language: str,
        target_language: str,
    ) -> TranslationResult:
        """Translate text via BHASHINI NMT (only after scrubbing PII) or clean passthrough."""
        scrubbed = scrub_pii(text)
        if source_language.lower() == target_language.lower():
            return TranslationResult(
                translated_text=scrubbed.scrubbed_text,
                source_language=source_language,
                target_language=target_language,
                provider="identity",
                pii_redacted_count=scrubbed.redacted_count,
            )

        if self._bhashini_enabled():
            try:
                translated = await self._bhashini_nmt(
                    text=scrubbed.scrubbed_text,
                    source_language=source_language,
                    target_language=target_language,
                )
                return TranslationResult(
                    translated_text=translated,
                    source_language=source_language,
                    target_language=target_language,
                    provider="bhashini",
                    pii_redacted_count=scrubbed.redacted_count,
                )
            except (httpx.HTTPError, KeyError, ValueError) as exc:
                logger.warning("BHASHINI NMT unavailable; returning scrubbed source: %s", exc)

        return TranslationResult(
            translated_text=scrubbed.scrubbed_text,
            source_language=source_language,
            target_language=target_language,
            provider="local_fallback",
            pii_redacted_count=scrubbed.redacted_count,
        )

    def _bhashini_enabled(self) -> bool:
        return (
            self._settings.speech_provider == "bhashini"
            and bool(self._settings.bhashini_user_id.strip())
            and bool(self._settings.bhashini_api_key.strip())
        )

    async def _bhashini_tts(self, *, text: str, language: str) -> str:
        payload = {
            "pipelineTasks": [
                {
                    "taskType": "tts",
                    "config": {"language": {"sourceLanguage": language[:2].lower()}},
                }
            ],
            "inputData": {"input": [{"source": text[:2000]}]},
        }
        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.post(
                self._settings.bhashini_pipeline_url,
                headers={"Authorization": self._settings.bhashini_api_key},
                json=payload,
            )
            resp.raise_for_status()
            data = resp.json()
        return str(data["pipelineResponse"][0]["audio"][0]["audioContent"])

    async def _bhashini_asr(self, *, audio_base64: str, language: str, mime: str) -> str:
        audio_format = mime.split("/")[-1].lower()
        payload = {
            "pipelineTasks": [
                {
                    "taskType": "asr",
                    "config": {
                        "language": {"sourceLanguage": language[:2].lower()},
                        "audioFormat": audio_format,
                    },
                }
            ],
            "inputData": {"audio": [{"audioContent": audio_base64}]},
        }
        async with httpx.AsyncClient(timeout=10.0) as client:
            resp = await client.post(
                self._settings.bhashini_pipeline_url,
                headers={"Authorization": self._settings.bhashini_api_key},
                json=payload,
            )
            resp.raise_for_status()
            data = resp.json()
        return str(data["pipelineResponse"][0]["output"][0]["source"])

    async def _bhashini_nmt(
        self, *, text: str, source_language: str, target_language: str
    ) -> str:
        payload = {
            "pipelineTasks": [
                {
                    "taskType": "translation",
                    "config": {
                        "language": {
                            "sourceLanguage": source_language[:2].lower(),
                            "targetLanguage": target_language[:2].lower(),
                        }
                    },
                }
            ],
            "inputData": {"input": [{"source": text[:4000]}]},
        }
        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.post(
                self._settings.bhashini_pipeline_url,
                headers={"Authorization": self._settings.bhashini_api_key},
                json=payload,
            )
            resp.raise_for_status()
            data = resp.json()
        return str(data["pipelineResponse"][0]["output"][0]["target"])
