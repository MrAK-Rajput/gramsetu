"""Resilient HTTP client for communicating with the isolated ai-service boundary."""

import asyncio
import json
import logging
from dataclasses import dataclass
from typing import Any
from urllib.error import URLError
from urllib.request import Request, urlopen

from app.core.config import Settings

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class AiClassificationPrediction:
    """ML prediction returned by ai-service POST /v1/classify."""

    category: str
    confidence: float
    department_name: str
    classifier_version: str


@dataclass(frozen=True)
class AiTranscriptionResult:
    """ASR result returned by ai-service POST /v1/speech/transcribe."""

    text: str
    language: str
    confidence: float
    provider: str


class AiServiceClient:
    """Best-effort async adapter calling ai-service; callers always keep deterministic fallback."""

    def __init__(self, settings: Settings) -> None:
        self._base_url = settings.ai_service_url.rstrip("/")
        self._api_key = settings.ai_service_api_key

    async def classify_grievance(
        self, description: str
    ) -> AiClassificationPrediction | None:
        """Request ML category prediction from ai-service, returning None on outage."""
        data = await self._post_json("/v1/classify", {"description": description[:4000]})
        if data is None:
            return None
        try:
            return AiClassificationPrediction(
                category=str(data["category"]),
                confidence=float(data["confidence"]),
                department_name=str(data["department_name"]),
                classifier_version=str(data.get("classifier_version", "ml-tfidf-v1")),
            )
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/classify response from ai-service: %s", exc)
            return None

    async def embed_text(self, text: str) -> list[float] | None:
        """Request a 768-dim normalized embedding vector from ai-service, or None on outage."""
        data = await self._post_json("/v1/embeddings", {"texts": [text[:4000]]})
        if data is None:
            return None
        try:
            vectors = data["vectors"]
            if not isinstance(vectors, list) or not vectors:
                return None
            first = vectors[0]
            if not isinstance(first, list) or len(first) != 768:
                return None
            return [float(v) for v in first]
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/embeddings response from ai-service: %s", exc)
            return None

    async def transcribe_audio(
        self,
        *,
        audio_base64: str,
        language: str,
        mime: str = "audio/wav",
    ) -> AiTranscriptionResult | None:
        """Forward recorded audio to ai-service ASR, returning None if unreachable."""
        data = await self._post_json(
            "/v1/speech/transcribe",
            {"audio_base64": audio_base64, "language": language, "mime": mime},
            timeout_seconds=10.0,
        )
        if data is None:
            return None
        try:
            return AiTranscriptionResult(
                text=str(data["text"]),
                language=str(data["language"]),
                confidence=float(data["confidence"]),
                provider=str(data["provider"]),
            )
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/speech/transcribe response from ai-service: %s", exc)
            return None

    async def _post_json(
        self,
        path: str,
        payload: dict[str, Any],
        *,
        timeout_seconds: float = 4.0,
    ) -> dict[str, Any] | None:
        url = f"{self._base_url}{path}"
        body = json.dumps(payload).encode("utf-8")
        req = Request(
            url,
            data=body,
            headers={
                "Content-Type": "application/json",
                "X-API-Key": self._api_key,
            },
            method="POST",
        )

        def _invoke() -> dict[str, Any]:
            with urlopen(req, timeout=timeout_seconds) as resp:  # noqa: S310
                if resp.status < 200 or resp.status >= 300:
                    raise OSError(f"ai-service returned HTTP {resp.status}")
                parsed = json.loads(resp.read().decode("utf-8"))
                if not isinstance(parsed, dict):
                    raise ValueError("Expected JSON object from ai-service")
                return parsed

        try:
            return await asyncio.to_thread(_invoke)
        except (OSError, URLError, ValueError, TimeoutError) as exc:
            logger.debug("ai-service call %s unavailable (%s); using local fallback", path, exc)
            return None
