"""Unit tests for Open-Meteo weather and data.gov.in Agmarknet feed normalization."""

import json
from collections.abc import Iterator
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit

from app.core.config import Settings
from app.services.hub_adapters import PublicFeedAdapter


@contextmanager
def _feed_server() -> Iterator[tuple[str, list[dict[str, list[str]]]]]:
    captured_queries: list[dict[str, list[str]]] = []

    class _Handler(BaseHTTPRequestHandler):
        def log_message(self, format: str, *args: object) -> None:
            return

        def do_GET(self) -> None:
            parsed = urlsplit(self.path)
            qs = parse_qs(parsed.query)
            captured_queries.append(qs)
            if parsed.path.startswith("/open-meteo"):
                body = json.dumps(
                    {
                        "current": {
                            "temperature_2m": 31.4,
                            "relative_humidity_2m": 54,
                            "precipitation": 1.2,
                            "weather_code": 2,
                        }
                    }
                ).encode("utf-8")
            elif parsed.path.startswith("/resource/"):
                # Simulate format=json verification & string-encoded OGD Agmarknet records
                if qs.get("format") != ["json"]:
                    self.send_response(400)
                    self.end_headers()
                    return
                if qs.get("filters[district]") == ["Sitapur"]:
                    body = json.dumps({"records": []}).encode("utf-8")
                else:
                    body = json.dumps(
                        {
                            "records": [
                                {
                                    "state": "Uttar Pradesh",
                                    "district": "Lucknow",
                                    "market": "Lucknow Mandi",
                                    "commodity": "Wheat",
                                    "min_price": "2250",
                                    "max_price": "2400",
                                    "modal_price": "2340.5",
                                    "arrival_date": "15/12/2026",
                                }
                            ]
                        }
                    ).encode("utf-8")
            else:
                self.send_response(500)
                self.end_headers()
                return
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    srv = ThreadingHTTPServer(("127.0.0.1", 0), _Handler)
    import threading

    thread = threading.Thread(target=srv.serve_forever, daemon=True)
    thread.start()
    try:
        yield f"http://127.0.0.1:{srv.server_port}", captured_queries
    finally:
        srv.shutdown()
        srv.server_close()


async def test_open_meteo_and_data_gov_normalization() -> None:
    """Open-Meteo and data.gov.in URLs normalize to Android-compatible schemas cleanly."""
    with _feed_server() as (base_url, captured):
        # Use standard Adapter hooks while intercepting host classification via URL path/override
        settings = Settings(
            app_env="development",
            imd_weather_feed_url=f"{base_url}/open-meteo",
            agmarknet_mandi_feed_url=f"{base_url}/resource/9ef84268?api-key=old&format=xml",
            agmarknet_api_key="test-ogd-key-1234",
        )
        adapter = PublicFeedAdapter(settings)

        weather_raw = await adapter._fetch_json_url(  # noqa: SLF001
            settings.imd_weather_feed_url or "",
            {"latitude": "27.5680", "longitude": "80.6790"},
        )
        weather = adapter._normalize_open_meteo(  # noqa: SLF001
            weather_raw,
            gp_name="Rampur GP",
            district="Sitapur",
            state="Uttar Pradesh",
        )
        assert weather is not None
        assert weather["is_fallback"] is False
        assert weather["source"] == "open_meteo_live"
        assert weather["temperature_c"] == 31.4
        assert weather["humidity_pct"] == 54
        assert weather["forecast"] == "Partly cloudy"

        # Verify _fetch_data_gov_mandi overrides format=xml -> format=json and retries state filter
        mandi_raw = await adapter._fetch_data_gov_mandi(  # noqa: SLF001
            settings.agmarknet_mandi_feed_url or "",
            district="Sitapur",
            state="Uttar Pradesh",
        )
        mandi = adapter._normalize_data_gov_mandi(  # noqa: SLF001
            mandi_raw,
            district="Sitapur",
            state="Uttar Pradesh",
        )
        assert mandi is not None
        assert mandi["is_fallback"] is False
        assert mandi["source"] == "agmarknet_live"
        assert mandi["market"] == "Lucknow Mandi"
        assert mandi["commodities"][0]["name"] == "Wheat"
        assert mandi["commodities"][0]["name_hi"] == "गेहूँ"
        assert mandi["commodities"][0]["modal_price"] == 2340.5
        assert mandi["commodities"][0]["min_price"] == 2250.0
        assert mandi["commodities"][0]["max_price"] == 2400.0
        # District query returned empty -> second attempt dropped district and succeeded
        assert any(q.get("api-key") == ["test-ogd-key-1234"] for q in captured)
        assert all(q.get("format") == ["json"] for q in captured[1:])


async def test_feed_adapter_falls_back_cleanly_when_offline() -> None:
    """Unreachable endpoints emit explicit is_fallback=True payloads without raising."""
    adapter = PublicFeedAdapter(
        Settings(
            app_env="development",
            imd_weather_feed_url="http://127.0.0.1:1/unreachable",
            agmarknet_mandi_feed_url="http://127.0.0.1:1/unreachable",
        )
    )
    weather, _, _ = await adapter.fetch_feed(
        source_type="weather",
        gp_name="Rampur GP",
        district="Sitapur",
        state="Uttar Pradesh",
    )
    mandi, _, _ = await adapter.fetch_feed(
        source_type="mandi",
        gp_name="Rampur GP",
        district="Sitapur",
        state="Uttar Pradesh",
    )
    assert weather["is_fallback"] is True
    assert weather["temperature_c"] is None
    assert mandi["is_fallback"] is True
    assert mandi["commodities"] == []
