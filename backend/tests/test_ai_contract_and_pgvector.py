"""Integration tests for backend <-> ai-service contract, ML routing, and pgvector duplicates."""

from uuid import UUID, uuid4

from httpx import ASGITransport, AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.core.config import Settings
from app.main import create_app
from app.models.core import Department, GrievanceEmbedding, ResidentProfile, User
from app.services.ai_client import AiClassificationPrediction, AiServiceClient
from tests.conftest import GP_ALPHA_ID


class _StubAiClient(AiServiceClient):
    """Test double simulating live ai-service responses vs outage."""

    def __init__(self, *, available: bool = True) -> None:
        super().__init__(Settings())
        self.available = available

    async def classify_grievance(
        self, description: str
    ) -> AiClassificationPrediction | None:
        if not self.available:
            return None
        return AiClassificationPrediction(
            category="sanitation",
            confidence=0.92,
            department_name="Drinking Water & Sanitation",
            classifier_version="ml-tfidf-v1",
        )

    async def embed_text(self, text: str) -> list[float] | None:
        if not self.available:
            return None
        if "handpump" in text.lower() or "tubewell" in text.lower():
            return [0.99, 0.14] + [0.0] * 766
        return [0.0, 1.0] + [0.0] * 766


async def test_ai_contract_ml_classify_pgvector_storage_and_failover(
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify ML classification, GrievanceEmbedding pgvector storage, and offline fallback."""
    uid = uuid4()
    dept_id = uuid4()
    async with db_session_factory() as session:
        session.add_all(
            [
                User(
                    id=uid,
                    tenant_id=GP_ALPHA_ID,
                    username="ai_tester",
                    pin_hash=hash_pin("4321"),
                    role=Role.RESIDENT.value,
                ),
                Department(
                    id=dept_id,
                    tenant_id=GP_ALPHA_ID,
                    name="Drinking Water & Sanitation",
                    contact="Jal Desk",
                ),
            ]
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid,
                tenant_id=GP_ALPHA_ID,
                display_name="AI Tester",
                language="hi",
            )
        )
        await session.commit()

    # 1. With ai-service online (stubbed at HTTP boundary)
    live_app = create_app(Settings(), ai_client=_StubAiClient(available=True))

    async with AsyncClient(
        transport=ASGITransport(app=live_app), base_url="http://backend.local"
    ) as client:
        login = await client.post(
            "/v1/auth/login",
            json={"tenant_id": str(GP_ALPHA_ID), "username": "ai_tester", "pin": "4321"},
        )
        assert login.status_code == 200
        tok = login.json()["access_token"]

        cls_resp = await client.post(
            "/v1/grievances/classify",
            headers={"Authorization": f"Bearer {tok}"},
            json={"description": "Garbage overflowing near lane"},
        )
        assert cls_resp.status_code == 200
        assert cls_resp.json()["classifier_version"] == "ml-tfidf-v1"
        assert cls_resp.json()["category"] == "sanitation"
        assert cls_resp.json()["department_id"] == str(dept_id)

        cid = str(uuid4())
        created = await client.post(
            "/v1/grievances",
            headers={"Authorization": f"Bearer {tok}", "Idempotency-Key": cid},
            json={
                "client_uuid": cid,
                "channel": "app",
                "category": "auto",
                "description": "Tubewell pump seized in ward 3",
                "latitude": 27.5700,
                "longitude": 80.6800,
            },
        )
        assert created.status_code == 201
        gid = UUID(created.json()["id"])

        async with db_session_factory() as session:
            emb = await session.scalar(
                select(GrievanceEmbedding).where(GrievanceEmbedding.grievance_id == gid)
            )
            assert emb is not None
            assert len(emb.vector) == 768

        # Paraphrased query ("Handpump broken" vs "Tubewell pump") matches via pgvector cosine!
        dup_resp = await client.post(
            "/v1/grievances/duplicate-check",
            headers={"Authorization": f"Bearer {tok}"},
            json={
                "description": "Handpump completely jammed",
                "latitude": 27.5701,
                "longitude": 80.6801,
            },
        )
        assert dup_resp.status_code == 200
        cands = dup_resp.json()["candidates"]
        assert len(cands) == 1
        assert cands[0]["id"] == str(gid)
        assert cands[0]["vector_similarity"] is not None
        assert cands[0]["vector_similarity"] >= 0.95

    # 2. When ai-service is unreachable, core workflows fall back cleanly without failing
    offline_app = create_app(Settings(), ai_client=_StubAiClient(available=False))
    async with AsyncClient(
        transport=ASGITransport(app=offline_app), base_url="http://backend.local"
    ) as client:
        login = await client.post(
            "/v1/auth/login",
            json={"tenant_id": str(GP_ALPHA_ID), "username": "ai_tester", "pin": "4321"},
        )
        tok = login.json()["access_token"]

        rule_cls = await client.post(
            "/v1/grievances/classify",
            headers={"Authorization": f"Bearer {tok}"},
            json={"description": "Handpump broken in ward 2"},
        )
        assert rule_cls.status_code == 200
        assert rule_cls.json()["classifier_version"] == "rule-v1"
        assert rule_cls.json()["category"] == "water"

        cid2 = str(uuid4())
        offline_submit = await client.post(
            "/v1/grievances",
            headers={"Authorization": f"Bearer {tok}", "Idempotency-Key": cid2},
            json={
                "client_uuid": cid2,
                "channel": "voice",
                "category": "auto",
                "description": "वार्ड 2 का हैंडपंप खराब है",
            },
        )
        assert offline_submit.status_code == 201
        assert offline_submit.json()["category"] == "water"
