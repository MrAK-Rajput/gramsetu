"""Tests for bilingual ML grievance classifier and 768-dim local/Gemini embeddings."""

import numpy as np
from httpx import ASGITransport, AsyncClient

from app.core.config import AiSettings
from app.main import create_ai_app

_BILINGUAL_CASES: list[tuple[str, str]] = [
    ("Handpump in ward 2 is broken and not pumping drinking water", "water"),
    ("वार्ड 3 में हैंडपंप तीन दिन से खराब है, पीने का पानी बंद है", "water"),
    ("Tap water pipeline leak causing dirty water near school", "water"),
    ("गांव की नाली जाम है और कूड़ा व कचरा सड़क पर फैल रहा है", "sanitation"),
    ("Garbage heap and overflowing open drain behind market", "sanitation"),
    ("मुख्य सड़क पर बड़े गड्ढे हो गए हैं और जलभराव है", "roads"),
    ("Culvert damaged on village approach road causing potholes", "roads"),
    ("बिजली का ट्रांसफार्मर जल गया है और गली की स्ट्रीट लाइट बंद है", "electricity"),
    ("Live electric wire hanging near bus stop pole", "electricity"),
    ("अस्पताल में बुखार की दवाई नहीं मिल रही, आंगनवाड़ी टीकाकरण भी बंद है", "health"),
    ("Clinic out of fever medicine and mosquito fogging needed", "health"),
    ("राशन कार्ड और वृद्धावस्था पेंशन का काम लंबित है", "general"),
]


async def test_ml_classifier_bilingual_accuracy_and_embedding_similarity() -> None:
    """Assert >=90% ML classification accuracy and semantic cosine ordering for 768-d vectors."""
    app = create_ai_app(AiSettings(ai_service_api_key="test-key", llm_api_key=""))
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://ai.local") as client:
        correct = 0
        for text, expected in _BILINGUAL_CASES:
            resp = await client.post(
                "/v1/classify",
                headers={"X-API-Key": "test-key"},
                json={"description": text},
            )
            assert resp.status_code == 200
            body = resp.json()
            assert body["department_name"]
            assert body["classifier_version"] in {"ml-tfidf-v1", "rule-fallback-v1"}
            if body["category"] == expected:
                correct += 1
        assert correct / len(_BILINGUAL_CASES) >= 0.90

        emb_resp = await client.post(
            "/v1/embeddings",
            headers={"X-API-Key": "test-key"},
            json={
                "texts": [
                    "वार्ड 2 का मुख्य हैंडपंप तीन दिन से खराब है",
                    "वार्ड 2 मुख्य हैंडपंप खराब है पानी नहीं आ रहा",
                    "बिजली का ट्रांसफार्मर और स्ट्रीट लाइट बंद है",
                ]
            },
        )
        assert emb_resp.status_code == 200
        emb_body = emb_resp.json()
        assert emb_body["dimensions"] == 768
        assert emb_body["model"] == "local-bilingual-h768"
        vecs = [np.asarray(v, dtype=np.float32) for v in emb_body["vectors"]]
        assert all(abs(float(np.linalg.norm(v)) - 1.0) < 1e-3 for v in vecs)
        sim_near = float(np.dot(vecs[0], vecs[1]))
        sim_unrelated = float(np.dot(vecs[0], vecs[2]))
        assert sim_near > sim_unrelated
        assert sim_near >= 0.55
