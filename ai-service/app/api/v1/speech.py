"""Speech synthesis, ASR transcription, and PII-scrubbed translation endpoints."""

from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Request, status

from app.asr_tts.provider import AsrUnavailableError, SpeechProvider
from app.core.security import verify_internal_api_key
from app.schemas.ai import (
    SynthesizeRequest,
    SynthesizeResponse,
    TranscribeRequest,
    TranscribeResponse,
    TranslateRequest,
    TranslateResponse,
)

router = APIRouter(prefix="/speech", tags=["speech"])


def get_speech_provider(request: Request) -> SpeechProvider:
    """Resolve SpeechProvider on FastAPI app state."""
    return request.app.state.speech_provider  # type: ignore[no-any-return]


@router.post("/synthesize", response_model=SynthesizeResponse)
async def synthesize_speech(
    payload: SynthesizeRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    provider: Annotated[SpeechProvider, Depends(get_speech_provider)],
) -> SynthesizeResponse:
    """Synthesize Hindi/English notice audio into WAV bytes."""
    result = await provider.synthesize(text=payload.text, language=payload.language)
    return SynthesizeResponse(
        audio_base64=result.audio_base64,
        mime=result.mime,
        provider=result.provider,
    )


@router.post("/transcribe", response_model=TranscribeResponse)
async def transcribe_speech(
    payload: TranscribeRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    provider: Annotated[SpeechProvider, Depends(get_speech_provider)],
) -> TranscribeResponse:
    """Transcribe recorded citizen/Sahayak speech into text."""
    try:
        result = await provider.transcribe(
            audio_base64=payload.audio_base64,
            language=payload.language,
            mime=payload.mime,
        )
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            detail=str(exc),
        ) from exc
    except AsrUnavailableError as exc:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(exc),
        ) from exc
    return TranscribeResponse(
        text=result.text,
        language=result.language,
        confidence=result.confidence,
        provider=result.provider,
    )


@router.post("/translate", response_model=TranslateResponse)
async def translate_text(
    payload: TranslateRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    provider: Annotated[SpeechProvider, Depends(get_speech_provider)],
) -> TranslateResponse:
    """Scrub PII and translate text via Google Gemini or clean local fallback."""
    result = await provider.translate(
        text=payload.text,
        source_language=payload.source_language,
        target_language=payload.target_language,
    )
    return TranslateResponse(
        translated_text=result.translated_text,
        source_language=result.source_language,
        target_language=result.target_language,
        provider=result.provider,
        pii_redacted_count=result.pii_redacted_count,
    )
