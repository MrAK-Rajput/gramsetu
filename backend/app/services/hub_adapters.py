"""Adapters for server TTS synthesis and public datasets (IMD, Agmarknet, portals, charter)."""

import asyncio
import base64
import hashlib
import json
import logging
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
from typing import Any
from urllib.error import URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from uuid import UUID, uuid4

from app.core.config import Settings
from app.repositories.media_repo import SqlAlchemyMediaRepository
from app.schemas.hub import CharterServiceItem, FeedSourceType
from app.services.storage_service import ObjectStorageService

logger = logging.getLogger(__name__)

MIME_TO_EXT = {
    "audio/wav": "wav",
    "audio/ogg": "ogg",
    "audio/mpeg": "mp3",
    "audio/aac": "aac",
    "audio/mp4": "m4a",
}


@dataclass(frozen=True)
class TtsHookResult:
    """Outcome of invoking the AI service TTS synthesis hook for a notice."""

    audio_asset_id: UUID | None
    tts_status: str


class NoticeTtsSynthesizer:
    """Server-side TTS hook contacting ai-service when available without blocking publishing."""

    def __init__(
        self,
        *,
        settings: Settings,
        storage_service: ObjectStorageService,
        media_repo: SqlAlchemyMediaRepository,
    ) -> None:
        self._settings = settings
        self._storage = storage_service
        self._media_repo = media_repo

    async def synthesize_for_notice(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        text: str,
        language: str,
    ) -> TtsHookResult:
        """Attempt remote AI TTS synthesis, store audio in MinIO + MediaAsset, or defer cleanly."""
        endpoint = f"{self._settings.ai_service_url.rstrip('/')}/v1/speech/synthesize"
        payload = json.dumps({"text": text[:2000], "language": language}).encode("utf-8")
        req = Request(
            endpoint,
            data=payload,
            headers={
                "Content-Type": "application/json",
                "X-API-Key": self._settings.ai_service_api_key,
            },
            method="POST",
        )

        def _invoke() -> tuple[bytes, str]:
            with urlopen(req, timeout=5.0) as resp:  # noqa: S310
                if resp.status < 200 or resp.status >= 300:
                    raise OSError(f"TTS endpoint returned HTTP {resp.status}")
                raw = resp.read()
                ctype = resp.headers.get("Content-Type", "application/json").split(";")[0].strip()
                if ctype == "application/json":
                    parsed = json.loads(raw.decode("utf-8"))
                    audio_bytes = base64.b64decode(str(parsed["audio_base64"]))
                    mime = str(parsed.get("mime", "audio/wav")).lower()
                    return audio_bytes, mime
                return raw, ctype.lower()

        try:
            audio_bytes, mime = await asyncio.to_thread(_invoke)
        except (OSError, URLError, ValueError, KeyError, TimeoutError) as exc:
            logger.warning("Server TTS synthesis unavailable; publishing text notice only: %s", exc)
            return TtsHookResult(audio_asset_id=None, tts_status="deferred_ai_unavailable")

        if mime not in MIME_TO_EXT or not audio_bytes:
            return TtsHookResult(audio_asset_id=None, tts_status="deferred_ai_unavailable")

        asset_id = uuid4()
        ext = MIME_TO_EXT[mime]
        object_key = f"{tenant_id}/{actor_id}/{asset_id}.{ext}"
        try:
            await self._storage.put_object(
                object_key=object_key,
                data=audio_bytes,
                content_type=mime,
            )
        except (OSError, URLError, TimeoutError) as exc:
            logger.warning("Object storage unavailable for generated TTS audio: %s", exc)
            return TtsHookResult(audio_asset_id=None, tts_status="deferred_ai_unavailable")

        checksum = hashlib.sha256(audio_bytes).hexdigest()
        asset = await self._media_repo.create_media_asset(
            asset_id=asset_id,
            tenant_id=tenant_id,
            owner_id=actor_id,
            object_key=object_key,
            mime=mime,
            size_bytes=len(audio_bytes),
            checksum=checksum,
        )
        return TtsHookResult(audio_asset_id=asset.id, tts_status="generated")


class PublicFeedAdapter:
    """Adapter fetching read-only IMD weather, Agmarknet mandi, portal links, and charter data."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    async def fetch_feed(
        self,
        *,
        source_type: FeedSourceType,
        gp_name: str,
        district: str,
        state: str,
    ) -> tuple[dict[str, Any], datetime, datetime]:
        """Fetch live public dataset if configured/reachable, or emit safe cached baseline."""
        now = datetime.now(UTC)
        expires_at = now + timedelta(seconds=self._settings.public_feed_ttl_seconds)

        if source_type == "weather":
            payload = await self._fetch_weather(gp_name=gp_name, district=district, state=state)
            return payload, now, expires_at
        if source_type == "mandi":
            payload = await self._fetch_mandi(district=district, state=state)
            return payload, now, expires_at
        return self.default_portal_links(state=state), now, expires_at

    def default_charter_services(self) -> list[CharterServiceItem]:
        """Canonical Gram Panchayat Citizen Charter service commitments."""
        return [
            CharterServiceItem(
                service_name="Handpump / Piped Water Repair",
                department="Drinking Water & Sanitation",
                sla_days=3,
                fee_text="Free",
                required_docs=["Location / Ward detail"],
            ),
            CharterServiceItem(
                service_name="Birth / Death Registration Certificate",
                department="Panchayat Secretariat",
                sla_days=7,
                fee_text="INR 20",
                required_docs=["Hospital slip or ASHA verification"],
            ),
            CharterServiceItem(
                service_name="Drainage & Streetlight Maintenance",
                department="Public Works & Sanitation",
                sla_days=5,
                fee_text="Free",
                required_docs=["Photo or Ward number"],
            ),
        ]

    def default_portal_links(self, *, state: str) -> dict[str, Any]:
        """Curated read-only government portal deep-links per ADR-0006."""
        return {
            "source": "statutory_portal_registry",
            "state": state,
            "links": [
                {
                    "id": "egramswaraj",
                    "title": "eGramSwaraj Portal",
                    "title_hi": "ई-ग्रामस्वराज पोर्टल",
                    "url": "https://egramswaraj.gov.in/",
                    "category": "works_and_budget",
                    "read_only": True,
                },
                {
                    "id": "jjm",
                    "title": "Jal Jeevan Mission Dashboard",
                    "title_hi": "जल जीवन मिशन डैशबोर्ड",
                    "url": "https://ejalshakti.gov.in/jjmreport/JJMIndia.aspx",
                    "category": "water",
                    "read_only": True,
                },
                {
                    "id": "sbm",
                    "title": "Swachh Bharat Mission (Gramin)",
                    "title_hi": "स्वच्छ भारत मिशन (ग्रामीण)",
                    "url": "https://sbm.gov.in/sbmgdashboard/statesdashboard.aspx",
                    "category": "sanitation",
                    "read_only": True,
                },
                {
                    "id": "cpgrams",
                    "title": "CPGRAMS Public Grievance Portal",
                    "title_hi": "सीपीग्राम्स शिकायत पोर्टल",
                    "url": "https://pgportal.gov.in/",
                    "category": "grievance",
                    "read_only": True,
                },
            ],
        }

    async def _fetch_weather(
        self,
        *,
        gp_name: str,
        district: str,
        state: str,
    ) -> dict[str, Any]:
        configured_url = self._settings.imd_weather_feed_url
        if configured_url:
            remote = await self._fetch_json_url(
                configured_url,
                {"district": district, "state": state},
            )
            if remote is not None:
                return {**remote, "source": "imd_live", "district": district, "state": state}
        return {
            "source": "imd_adapter_fallback",
            "is_fallback": True,
            "notice": "Live IMD feed unavailable; showing reference conditions only.",
            "notice_hi": "लाइव मौसम सेवा उपलब्ध नहीं है; केवल संदर्भ जानकारी दिखाई जा रही है।",
            "station": f"{gp_name} ({district}, {state})",
            "temperature_c": None,
            "humidity_pct": None,
            "rainfall_mm": None,
            "forecast": "Forecast unavailable offline",
            "forecast_hi": "ऑफ़लाइन मौसम पूर्वानुमान उपलब्ध नहीं है",
        }

    async def _fetch_mandi(self, *, district: str, state: str) -> dict[str, Any]:
        configured_url = self._settings.agmarknet_mandi_feed_url
        if configured_url:
            remote = await self._fetch_json_url(
                configured_url,
                {"district": district, "state": state},
            )
            if remote is not None:
                return {**remote, "source": "agmarknet_live", "district": district, "state": state}
        return {
            "source": "agmarknet_adapter_fallback",
            "is_fallback": True,
            "notice": "Live Agmarknet feed unavailable; prices may not reflect today's auction.",
            "notice_hi": "लाइव मंडी भाव उपलब्ध नहीं हैं; आज के भाव अलग हो सकते हैं।",
            "market": f"{district} Mandi",
            "state": state,
            "unit": "INR/Quintal",
            "commodities": [],
        }

    async def _fetch_json_url(
        self,
        base_url: str,
        query: dict[str, str],
    ) -> dict[str, Any] | None:
        sep = "&" if "?" in base_url else "?"
        full_url = f"{base_url}{sep}{urlencode(query)}"
        req = Request(full_url, method="GET")

        def _get() -> dict[str, Any]:
            with urlopen(req, timeout=4.0) as resp:  # noqa: S310
                if resp.status < 200 or resp.status >= 300:
                    raise OSError(f"HTTP {resp.status}")
                loaded = json.loads(resp.read().decode("utf-8"))
                if not isinstance(loaded, dict):
                    raise ValueError("Expected JSON object payload from public feed adapter")
                return loaded

        try:
            return await asyncio.to_thread(_get)
        except (OSError, URLError, ValueError, TimeoutError) as exc:
            logger.warning("Public feed adapter fetch failed (%s); using fallback", exc)
            return None
