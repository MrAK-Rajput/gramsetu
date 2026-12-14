"""Tests for AI triage auto-forwarding, SLA sorting/breaches, override feedback & RAG sync."""

from datetime import UTC, datetime, timedelta
from typing import Any
from uuid import UUID, uuid4

from httpx import ASGITransport, AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.core.config import Settings
from app.main import create_app
from app.models.core import (
    AiFeedbackEvent,
    Department,
    Grievance,
    GrievanceEmbedding,
    InspectionTask,
    ResidentProfile,
    User,
)
from app.services.ai_client import (
    AiRagSyncResult,
    AiServiceClient,
    AiTriageResult,
)
from tests.conftest import GP_ALPHA_ID


class _MockProductionAiClient(AiServiceClient):
    """Test double verifying backend <-> ai-service triage, embedding model & RAG sync."""

    def __init__(self) -> None:
        super().__init__(Settings())
        self.synced_batches: list[list[dict[str, Any]]] = []

    async def triage_grievance(
        self,
        description: str,
        *,
        channel: str = "app",
        deep_triage: bool = False,
    ) -> AiTriageResult | None:
        if "wire" in description.lower() or "taar" in description.lower():
            return AiTriageResult(
                category="electricity",
                secondary_categories=[],
                department_name="Public Works & Drainage",
                priority="urgent",
                urgency_score=95,
                recommended_sla_hours=4,
                detected_language="hi-en",
                confidence=0.93,
                sub_issue="electrocution_hazard",
                safety_flags=["electrocution_hazard"],
                bilingual_summary_en="Hanging live wire near school",
                bilingual_summary_hi="स्कूल के पास बिजली का तार लटक रहा है",
                suggested_checklist=["Isolate LT line", "Capture pole photo"],
                rationale="Electrocution hazard detected",
                triage_provider="gemini-triage:gemini-3.5-flash-lite",
                pii_redacted_count=0,
                matched_rules=["electrocution_hazard"],
            )
        return AiTriageResult(
            category="general",
            secondary_categories=[],
            department_name="Panchayat Secretariat",
            priority="normal",
            urgency_score=38,
            recommended_sla_hours=72,
            detected_language="en",
            confidence=0.62,
            sub_issue="ration_card_update",
            safety_flags=[],
            bilingual_summary_en="Ration card query",
            bilingual_summary_hi="राशन कार्ड कार्य",
            suggested_checklist=["Verify card"],
            rationale="Routine request below auto-forward confidence",
            triage_provider="ml-tfidf-v1",
            pii_redacted_count=0,
            matched_rules=[],
        )

    async def embed_text_with_model(self, text: str) -> tuple[list[float], str] | None:
        vec = [0.8, 0.6] + [0.0] * 766
        return vec, "gemini-embedding-001"

    async def sync_rag_corpus(
        self,
        *,
        verified_chunks: list[dict[str, Any]],
        skipped_unverified_documents: int = 0,
    ) -> AiRagSyncResult | None:
        self.synced_batches.append(verified_chunks)
        return AiRagSyncResult(
            indexed_documents=len({c["doc_id"] for c in verified_chunks}),
            skipped_unverified_documents=skipped_unverified_documents,
            indexed_chunks=len(verified_chunks),
            embedding_model="gemini-embedding-001",
        )


async def _seed_user(
    session_factory: async_sessionmaker[AsyncSession],
    *,
    username: str,
    role: Role,
) -> UUID:
    uid = uuid4()
    async with session_factory() as session:
        session.add(
            User(
                id=uid,
                tenant_id=GP_ALPHA_ID,
                username=username,
                pin_hash=hash_pin("4321"),
                role=role.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid,
                tenant_id=GP_ALPHA_ID,
                display_name=username.title(),
                language="hi",
            )
        )
        await session.commit()
    return uid


async def _login(client: AsyncClient, username: str) -> str:
    resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(GP_ALPHA_ID), "username": username, "pin": "4321"},
    )
    assert resp.status_code == 200
    return str(resp.json()["access_token"])


async def test_auto_forward_sla_sorting_override_feedback_and_rag_sync(
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Exercise full Option A auto-forwarding, SLA sort, override telemetry & Postgres RAG sync."""
    await _seed_user(db_session_factory, username="res_auto", role=Role.RESIDENT)
    fw1_id = await _seed_user(db_session_factory, username="fw_alpha", role=Role.FIELD_WORKER)
    await _seed_user(db_session_factory, username="off_admin", role=Role.ADMIN)

    async with db_session_factory() as session:
        session.add_all(
            [
                Department(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    name="Public Works & Drainage",
                    contact="PWD Desk",
                ),
                Department(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    name="Panchayat Secretariat",
                    contact="Sachiv Desk",
                ),
            ]
        )
        await session.commit()

    ai_stub = _MockProductionAiClient()
    app = create_app(Settings(), ai_client=ai_stub)
    async with AsyncClient(
        transport=ASGITransport(app=app), base_url="http://backend.local"
    ) as client:
        res_tok = await _login(client, "res_auto")
        admin_tok = await _login(client, "off_admin")

        # 1. Submit low-priority routine ticket first
        cid_low = str(uuid4())
        r_low = await client.post(
            "/v1/grievances",
            headers={"Authorization": f"Bearer {res_tok}", "Idempotency-Key": cid_low},
            json={
                "client_uuid": cid_low,
                "channel": "app",
                "category": "auto",
                "description": "Ration card family member addition request",
            },
        )
        assert r_low.status_code == 201
        low_body = r_low.json()
        assert low_body["status"] == "SUBMITTED"  # conf 0.62 < 0.80 stays in SUBMITTED
        assert low_body["priority"] == "normal"

        # 2. Submit urgent live-wire hazard second -> auto-forwarded & Task created
        cid_urg = str(uuid4())
        r_urg = await client.post(
            "/v1/grievances",
            headers={"Authorization": f"Bearer {res_tok}", "Idempotency-Key": cid_urg},
            json={
                "client_uuid": cid_urg,
                "channel": "app",
                "category": "auto",
                "description": "Live wire hanging on pole near school taar latak raha hai",
            },
        )
        assert r_urg.status_code == 201
        urg_body = r_urg.json()
        assert urg_body["category"] == "electricity"
        assert urg_body["priority"] == "urgent"
        assert urg_body["status"] == "ASSIGNED"
        assert urg_body["assignee_id"] == str(fw1_id)
        assert urg_body["sla_due_at"] is not None

        # Verify embedding_model tag + InspectionTask auto-creation
        async with db_session_factory() as session:
            emb = await session.scalar(
                select(GrievanceEmbedding).where(
                    GrievanceEmbedding.grievance_id == UUID(urg_body["id"])
                )
            )
            assert emb is not None
            assert emb.embedding_model == "gemini-embedding-001"
            tasks = (
                await session.scalars(
                    select(InspectionTask).where(InspectionTask.assignee_id == fw1_id)
                )
            ).all()
            assert len(tasks) >= 1

        # 3. Priority+SLA sorting returns urgent ticket ahead of older routine ticket
        q_resp = await client.get(
            "/v1/grievances?sort=priority_sla",
            headers={"Authorization": f"Bearer {admin_tok}"},
        )
        assert q_resp.status_code == 200
        listed = q_resp.json()["items"]
        assert listed[0]["id"] == urg_body["id"]

        # 4. Admin can create custom department, list assignable staff & override assignment/status
        dept_resp = await client.post(
            "/v1/admin/departments",
            headers={"Authorization": f"Bearer {admin_tok}"},
            json={"name": "Solar & Streetlight Cell", "contact": "lineman@gp.local"},
        )
        assert dept_resp.status_code == 201
        new_dept_id = dept_resp.json()["id"]

        staff_resp = await client.get(
            "/v1/admin/users/assignable",
            headers={"Authorization": f"Bearer {admin_tok}"},
        )
        assert staff_resp.status_code == 200
        assert any(u["id"] == str(fw1_id) for u in staff_resp.json()["items"])

        override_resp = await client.post(
            f"/v1/admin/grievances/{urg_body['id']}/assign",
            headers={"Authorization": f"Bearer {admin_tok}"},
            json={
                "category": "roads",
                "department_id": new_dept_id,
                "assignee_id": str(fw1_id),
                "priority": "high",
                "status": "IN_PROGRESS",
                "note": "Admin rerouted to Solar & Streetlight Cell",
            },
        )
        assert override_resp.status_code == 200
        ov = override_resp.json()
        assert ov["category"] == "roads"
        assert ov["department_id"] == new_dept_id
        assert ov["assignee_id"] == str(fw1_id)
        assert ov["priority"] == "high"
        assert ov["status"] == "IN_PROGRESS"

        async with db_session_factory() as session:
            fb = await session.scalar(
                select(AiFeedbackEvent).where(AiFeedbackEvent.grievance_id == UUID(urg_body["id"]))
            )
            assert fb is not None
            assert fb.corrected_json["category"] == "roads"

        # 5. SLA breach scanner escalates overdue routine ticket cleanly
        async with db_session_factory() as session:
            g_low = await session.get(Grievance, UUID(low_body["id"]))
            assert g_low is not None
            g_low.sla_due_at = datetime.now(UTC) - timedelta(hours=2)
            await session.commit()

        sla_resp = await client.post(
            "/v1/admin/sla/check-breaches",
            headers={"Authorization": f"Bearer {admin_tok}"},
        )
        assert sla_resp.status_code == 200
        assert sla_resp.json()["breached_count"] == 1
        assert low_body["id"] in sla_resp.json()["escalated_ids"]

        # 6. Postgres scheme document chunking + verify auto-sync to ai-service
        doc_resp = await client.post(
            "/v1/admin/documents",
            headers={"Authorization": f"Bearer {admin_tok}"},
            json={
                "title": "Gram Panchayat Solar Maintenance SOP",
                "source_url": "https://panchayat.gov.in/solar-sop",
                "publisher": "MNRE State Cell",
                "language": "en",
                "sector": "electricity",
                "raw_text": (
                    "# Battery Check\n"
                    "Solar streetlight batteries must be inspected quarterly.\n\n"
                    "# Replacement Window\n"
                    "Faulty LED luminaires are replaced within 48 hours."
                ),
            },
        )
        assert doc_resp.status_code == 201
        doc_id = doc_resp.json()["id"]
        assert doc_resp.json()["chunk_count"] == 2

        chunks_resp = await client.get(
            f"/v1/admin/documents/{doc_id}/chunks",
            headers={"Authorization": f"Bearer {admin_tok}"},
        )
        assert chunks_resp.status_code == 200
        assert len(chunks_resp.json()["items"]) == 2

        verify_resp = await client.post(
            f"/v1/admin/documents/{doc_id}/verify",
            headers={"Authorization": f"Bearer {admin_tok}"},
            json={"decision": "verified", "note": "Verified by admin"},
        )
        assert verify_resp.status_code == 200
        assert len(ai_stub.synced_batches) == 1
        assert len(ai_stub.synced_batches[0]) == 2
