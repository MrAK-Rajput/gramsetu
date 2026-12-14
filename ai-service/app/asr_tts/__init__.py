"""Speech adapter package (Google Gemini free-tier ASR/TTS/translation + local WAV fallback)."""

from app.asr_tts.provider import (
    SpeechProvider,
    SynthesisResult,
    TranscriptionResult,
    TranslationResult,
)

__all__ = [
    "SpeechProvider",
    "SynthesisResult",
    "TranscriptionResult",
    "TranslationResult",
]
