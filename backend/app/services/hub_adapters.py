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
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit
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


_WMO_WEATHER_MAP: dict[int, tuple[str, str]] = {
    0: ("Clear sky", "साफ मौसम"),
    1: ("Mainly clear", "मुख्यतः साफ मौसम"),
    2: ("Partly cloudy", "आंशिक बादल"),
    3: ("Overcast", "बादल छाए रहेंगे"),
    45: ("Fog", "कोहरा"),
    48: ("Depositing rime fog", "घना कोहरा"),
    51: ("Light drizzle", "हल्की बूंदाबांदी"),
    61: ("Slight rain", "हल्की बारिश"),
    63: ("Moderate rain", "मध्यम बारिश"),
    65: ("Heavy rain", "तेज बारिश"),
    80: ("Rain showers", "बारिश की बौछारें"),
    95: ("Thunderstorm", "गरज के साथ आंधी"),
}

_DISTRICT_COORDS_FALLBACK: dict[str, tuple[float, float]] = {
    "sitapur": (27.568, 80.679),
    "barabanki": (26.924, 81.186),
    "lucknow": (26.8467, 80.9462),
    "kanpur": (26.4499, 80.3319),
    "varanasi": (25.3176, 82.9739),
    "patna": (25.5941, 85.1376),
    "jaipur": (26.9124, 75.7873),
    "bhopal": (23.2599, 77.4126),
}

_COMMODITY_HI_MAP: dict[str, str] = {
    "wheat": "गेहूँ",
    "paddy": "धान",
    "rice": "चावल",
    "potato": "आलू",
    "onion": "प्याज",
    "tomato": "टमाटर",
    "mustard": "सरसों",
    "maize": "मक्का",
    "gram": "चना",
    "sugarcane": "गन्ना",
}


def _to_float(value: Any) -> float | None:
    if value is None:
        return None
    try:
        return float(str(value).strip())
    except (TypeError, ValueError):
        return None


def _translate_commodity_hi(name: str) -> str | None:
    lowered = name.lower()
    for key, hi_label in _COMMODITY_HI_MAP.items():
        if key in lowered:
            return hi_label
    return None


class PublicFeedAdapter:
    """Adapter for IMD/Open-Meteo weather, Agmarknet mandi, portal links, and charter data."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    async def fetch_feed(
        self,
        *,
        source_type: FeedSourceType,
        gp_name: str,
        district: str,
        state: str,
        latitude: float | None = None,
        longitude: float | None = None,
    ) -> tuple[dict[str, Any], datetime, datetime]:
        """Fetch live public dataset if configured/reachable, or emit safe cached baseline."""
        now = datetime.now(UTC)
        expires_at = now + timedelta(seconds=self._settings.public_feed_ttl_seconds)

        if source_type == "weather":
            payload = await self._fetch_weather(
                gp_name=gp_name,
                district=district,
                state=state,
                latitude=latitude,
                longitude=longitude,
            )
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
        latitude: float | None = None,
        longitude: float | None = None,
    ) -> dict[str, Any]:
        configured_url = (self._settings.imd_weather_feed_url or "").strip()
        if configured_url:
            if "open-meteo.com" in configured_url.lower():
                lat, lon = self._resolve_coordinates(district, latitude, longitude)
                remote = await self._fetch_json_url(
                    configured_url,
                    {
                        "latitude": f"{lat:.4f}",
                        "longitude": f"{lon:.4f}",
                        "current": "temperature_2m,relative_humidity_2m,precipitation,weather_code",
                    },
                )
                normalized = self._normalize_open_meteo(
                    remote, gp_name=gp_name, district=district, state=state
                )
                if normalized is not None:
                    return normalized
            else:
                query = {"district": district, "state": state}
                headers: dict[str, str] = {}
                if self._settings.imd_weather_api_key:
                    headers["X-API-Key"] = self._settings.imd_weather_api_key.strip()
                remote = await self._fetch_json_url(configured_url, query, headers=headers)
                if remote is not None:
                    return {
                        **remote,
                        "source": "imd_live",
                        "is_fallback": False,
                        "district": district,
                        "state": state,
                    }
        return {
            "source": "imd_adapter_fallback",
            "is_fallback": True,
            "notice": "Live weather feed unavailable; showing reference conditions only.",
            "notice_hi": "लाइव मौसम सेवा उपलब्ध नहीं है; केवल संदर्भ जानकारी दिखाई जा रही है।",
            "station": f"{gp_name} ({district}, {state})",
            "temperature_c": None,
            "humidity_pct": None,
            "rainfall_mm": None,
            "forecast": "Forecast unavailable offline",
            "forecast_hi": "ऑफ़लाइन मौसम पूर्वानुमान उपलब्ध नहीं है",
        }

    async def _fetch_mandi(self, *, district: str, state: str) -> dict[str, Any]:
        configured_url = (self._settings.agmarknet_mandi_feed_url or "").strip()
        if configured_url:
            if "api.data.gov.in" in configured_url.lower():
                remote = await self._fetch_data_gov_mandi(
                    configured_url, district=district, state=state
                )
                normalized = self._normalize_data_gov_mandi(
                    remote, district=district, state=state
                )
                if normalized is not None:
                    return normalized
            else:
                headers: dict[str, str] = {}
                if self._settings.agmarknet_api_key:
                    headers["X-API-Key"] = self._settings.agmarknet_api_key.strip()
                remote = await self._fetch_json_url(
                    configured_url, {"district": district, "state": state}, headers=headers
                )
                if remote is not None:
                    return {
                        **remote,
                        "source": "agmarknet_live",
                        "is_fallback": False,
                        "district": district,
                        "state": state,
                    }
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

    def _resolve_coordinates(
        self,
        district: str,
        latitude: float | None,
        longitude: float | None,
    ) -> tuple[float, float]:
        if latitude is not None and longitude is not None:
            return latitude, longitude
        return _DISTRICT_COORDS_FALLBACK.get(district.strip().lower(), (26.8467, 80.9462))

    def _normalize_open_meteo(
        self,
        remote: dict[str, Any] | None,
        *,
        gp_name: str,
        district: str,
        state: str,
    ) -> dict[str, Any] | None:
        if remote is None or not isinstance(remote.get("current"), dict):
            return None
        current = remote["current"]
        code_raw = current.get("weather_code")
        code = int(code_raw) if isinstance(code_raw, int | float) else 0
        en_forecast, hi_forecast = _WMO_WEATHER_MAP.get(code, ("Clear / Variable", "सामान्य मौसम"))
        humidity_val = _to_float(current.get("relative_humidity_2m"))
        return {
            "source": "open_meteo_live",
            "is_fallback": False,
            "station": f"{gp_name} ({district}, {state})",
            "district": district,
            "state": state,
            "temperature_c": _to_float(current.get("temperature_2m")),
            "humidity_pct": int(round(humidity_val)) if humidity_val is not None else None,
            "rainfall_mm": _to_float(current.get("precipitation")),
            "forecast": en_forecast,
            "forecast_hi": hi_forecast,
        }

    async def _fetch_data_gov_mandi(
        self,
        raw_url: str,
        *,
        district: str,
        state: str,
    ) -> dict[str, Any] | None:
        parts = urlsplit(raw_url)
        base_params = dict(parse_qsl(parts.query, keep_blank_values=False))
        api_key = (self._settings.agmarknet_api_key or base_params.get("api-key") or "").strip()
        clean_base = urlunsplit((parts.scheme, parts.netloc, parts.path, "", ""))

        attempts: list[dict[str, str]] = [
            {"filters[state]": state, "filters[district]": district, "limit": "25"},
            {"filters[state]": state, "limit": "25"},
            {"limit": "20"},
        ]
        for extra in attempts:
            query: dict[str, str] = {"format": "json", **extra}
            if api_key:
                query["api-key"] = api_key
            remote = await self._fetch_json_url(clean_base, query, timeout=10.0)
            if remote is not None and isinstance(remote.get("records"), list) and remote["records"]:
                return remote
        return None

    def _normalize_data_gov_mandi(
        self,
        remote: dict[str, Any] | None,
        *,
        district: str,
        state: str,
    ) -> dict[str, Any] | None:
        if remote is None:
            return None
        records = remote.get("records")
        if not isinstance(records, list) or not records:
            return None

        commodities: list[dict[str, Any]] = []
        market_label = f"{district} Mandi"
        state_label = state
        seen: set[tuple[str, str]] = set()
        for row in records:
            if not isinstance(row, dict):
                continue
            name = str(row.get("commodity") or "").strip()
            modal = _to_float(row.get("modal_price"))
            if not name or modal is None:
                continue
            row_market = str(row.get("market") or market_label).strip()
            if len(commodities) == 0 and row_market:
                market_label = row_market
            if len(commodities) == 0 and row.get("state"):
                state_label = str(row["state"]).strip()
            dedupe_key = (name.lower(), row_market.lower())
            if dedupe_key in seen:
                continue
            seen.add(dedupe_key)
            commodities.append(
                {
                    "name": name,
                    "name_hi": _translate_commodity_hi(name),
                    "modal_price": modal,
                    "min_price": _to_float(row.get("min_price")),
                    "max_price": _to_float(row.get("max_price")),
                    "market": row_market,
                    "arrival_date": row.get("arrival_date"),
                }
            )
            if len(commodities) >= 12:
                break

        if not commodities:
            return None
        return {
            "source": "agmarknet_live",
            "is_fallback": False,
            "market": market_label,
            "district": district,
            "state": state_label,
            "unit": "INR/Quintal",
            "commodities": commodities,
        }

    async def _fetch_json_url(
        self,
        base_url: str,
        query: dict[str, str],
        *,
        headers: dict[str, str] | None = None,
        timeout: float = 5.0,
    ) -> dict[str, Any] | None:
        parts = urlsplit(base_url)
        merged_params = dict(parse_qsl(parts.query, keep_blank_values=False))
        merged_params.update(query)
        full_url = urlunsplit(
            (parts.scheme, parts.netloc, parts.path, urlencode(merged_params), "")
        )
        req = Request(full_url, headers=headers or {}, method="GET")

        def _get() -> dict[str, Any]:
            with urlopen(req, timeout=timeout) as resp:  # noqa: S310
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
