"""SpeechProvider abstraction with Google Gemini API (ASR/TTS/translation) + local fallback."""

import base64
import io
import logging
import math
import struct
import wave
from dataclasses import dataclass

from google import genai
from google.genai import types
from pydantic import BaseModel, Field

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
    """Translated text after PII scrubbing."""

    translated_text: str
    source_language: str
    target_language: str
    provider: str
    pii_redacted_count: int


class _GeminiAsrSchema(BaseModel):
    text: str = Field(description="Clean verbatim transcript in native script (Devanagari/Latin).")
    detected_language: str = Field(description="ISO-639-1 code such as 'hi' or 'en'.")


class _GeminiTranslateSchema(BaseModel):
    translated_text: str = Field(
        description="Accurate translation preserving any [REDACTED_*] PII placeholders."
    )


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


def _ensure_wav_bytes(raw_audio: bytes, *, sample_rate: int = 24000) -> bytes:
    """Wrap raw 16-bit mono PCM audio in a RIFF/WAVE header if not already WAV-formatted."""
    if raw_audio[:4] == b"RIFF" and len(raw_audio) >= 12 and raw_audio[8:12] == b"WAVE":
        return raw_audio
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(raw_audio)
    return buf.getvalue()


class SpeechProvider:
    """Unified Google Gemini free-tier + local offline fallback speech adapter."""

    def __init__(self, settings: AiSettings) -> None:
        self._settings = settings

    async def synthesize(self, *, text: str, language: str) -> SynthesisResult:
        """Synthesize speech audio via Gemini TTS when configured, else valid local WAV."""
        if self._gemini_speech_enabled():
            try:
                audio_b64 = await self._gemini_tts(text=text, language=language)
                if audio_b64:
                    return SynthesisResult(
                        audio_base64=audio_b64, mime="audio/wav", provider="gemini"
                    )
            except Exception as exc:  # noqa: BLE001 — fallback keeps offline workflows intact
                logger.warning("Gemini TTS unavailable; falling back locally: %s", exc)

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
        """Transcribe recorded audio via Gemini Audio Understanding, else local placeholder."""
        try:
            raw_bytes = base64.b64decode(audio_base64, validate=True)
        except ValueError as exc:
            raise ValueError("Invalid base64 audio payload") from exc
        if not raw_bytes:
            raise ValueError("Audio payload cannot be empty")

        if self._gemini_speech_enabled():
            try:
                transcript, detected_lang = await self._gemini_asr(
                    raw_bytes=raw_bytes, language=language, mime=mime
                )
                if transcript.strip():
                    return TranscriptionResult(
                        text=transcript.strip(),
                        language=detected_lang or language,
                        confidence=0.92,
                        provider="gemini",
                    )
            except Exception as exc:  # noqa: BLE001
                logger.warning("Gemini ASR unavailable; falling back locally: %s", exc)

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
        """Translate text via Gemini (strictly after PII scrubbing) or clean passthrough."""
        scrubbed = scrub_pii(text)
        if source_language.lower() == target_language.lower():
            return TranslationResult(
                translated_text=scrubbed.scrubbed_text,
                source_language=source_language,
                target_language=target_language,
                provider="identity",
                pii_redacted_count=scrubbed.redacted_count,
            )

        if self._gemini_speech_enabled():
            try:
                translated = await self._gemini_translate(
                    text=scrubbed.scrubbed_text,
                    source_language=source_language,
                    target_language=target_language,
                )
                if translated.strip():
                    return TranslationResult(
                        translated_text=translated.strip(),
                        source_language=source_language,
                        target_language=target_language,
                        provider="gemini",
                        pii_redacted_count=scrubbed.redacted_count,
                    )
            except Exception as exc:  # noqa: BLE001
                logger.warning("Gemini translation unavailable; returning scrubbed source: %s", exc)

        return TranslationResult(
            translated_text=scrubbed.scrubbed_text,
            source_language=source_language,
            target_language=target_language,
            provider="local_fallback",
            pii_redacted_count=scrubbed.redacted_count,
        )

    def _gemini_speech_enabled(self) -> bool:
        return self._settings.speech_provider == "gemini" and bool(
            self._settings.effective_llm_api_key
        )

    async def _gemini_tts(self, *, text: str, language: str) -> str | None:
        client = genai.Client(api_key=self._settings.effective_llm_api_key)
        lang_hint = "Hindi" if language.lower().startswith("hi") else "English"
        prompt = f"Read clearly and calmly in {lang_hint}: {text[:2000]}"
        response = await client.aio.models.generate_content(
            model=self._settings.tts_model_name,
            contents=prompt,
            config=types.GenerateContentConfig(
                response_modalities=["AUDIO"],
                speech_config=types.SpeechConfig(
                    voice_config=types.VoiceConfig(
                        prebuilt_voice_config=types.PrebuiltVoiceConfig(
                            voice_name=self._settings.tts_voice_name
                        )
                    )
                ),
            ),
        )
        parts = response.parts or []
        for part in parts:
            if part.inline_data and part.inline_data.data:
                wav_bytes = _ensure_wav_bytes(bytes(part.inline_data.data))
                return base64.b64encode(wav_bytes).decode("ascii")
        return None

    async def _gemini_asr(self, *, raw_bytes: bytes, language: str, mime: str) -> tuple[str, str]:
        client = genai.Client(api_key=self._settings.effective_llm_api_key)
        lang_hint = "Hindi (Devanagari)" if language.lower().startswith("hi") else "English/Hindi"
        prompt = (
            f"Transcribe this rural Indian civic audio message verbatim in {lang_hint}. "
            "Do not invent words or summarize."
        )
        response = await client.aio.models.generate_content(
            model=self._settings.asr_model_name,
            contents=[
                prompt,
                types.Part.from_bytes(data=raw_bytes, mime_type=mime),
            ],
            config=types.GenerateContentConfig(
                response_mime_type="application/json",
                response_json_schema=_GeminiAsrSchema.model_json_schema(),
                max_output_tokens=600,
            ),
        )
        parsed = _GeminiAsrSchema.model_validate_json((response.text or "").strip())
        return parsed.text, parsed.detected_language

    async def _gemini_translate(
        self, *, text: str, source_language: str, target_language: str
    ) -> str:
        client = genai.Client(api_key=self._settings.effective_llm_api_key)
        system_inst = (
            "Translate accurately between Indian languages (Hindi/English). "
            "Preserve any [REDACTED_*] tokens verbatim and output JSON only."
        )
        prompt = f"Translate from {source_language} to {target_language}: {text[:4000]}"
        response = await client.aio.models.generate_content(
            model=self._settings.llm_model_name,
            contents=prompt,
            config=types.GenerateContentConfig(
                system_instruction=system_inst,
                response_mime_type="application/json",
                response_json_schema=_GeminiTranslateSchema.model_json_schema(),
                max_output_tokens=600,
            ),
        )
        parsed = _GeminiTranslateSchema.model_validate_json((response.text or "").strip())
        return parsed.translated_text
