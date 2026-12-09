"""Real PostgreSQL tests for RAG corpus submission, verifier-only approval, and /v1/schemes."""

from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import AuditLog, ResidentProfile, User
from tests.conftest import GP_ALPHA_ID


async def _login_role(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    username: str,
    role: Role,
    pin: str = "4321",
) -> tuple[str, UUID]:
    uid = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=uid,
                tenant_id=GP_ALPHA_ID,
                username=username,
                pin_hash=hash_pin(pin),
                role=role.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid,
                tenant_id=GP_ALPHA_ID,
                display_name=username.title(),
                language="en",
            )
        )
        await session.commit()
    resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(GP_ALPHA_ID), "username": username, "pin": pin},
    )
    assert resp.status_code == 200
    return str(resp.json()["access_token"]), uid


async def test_corpus_verification_workflow_rbac_and_audit_log(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Only verifier/admin can verify/retire docs; pending docs are hidden from /v1/schemes."""
    official_token, _ = await _login_role(
        client, db_session_factory, username="corpus_official", role=Role.OFFICIAL
    )
    verifier_token, verifier_uid = await _login_role(
        client, db_session_factory, username="corpus_verifier", role=Role.VERIFIER
    )
    guest_resp = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    assert guest_resp.status_code == 200
    guest_token = str(guest_resp.json()["access_token"])

    # 1. Guest denied admin document endpoints
    assert (
        await client.post(
            "/v1/admin/documents",
            headers={"Authorization": f"Bearer {guest_token}"},
            json={
                "title": "Unauthorized Doc",
                "source_url": "https://gov.example.in/doc.pdf",
                "publisher": "DDWS",
                "language": "en",
                "sector": "water_sanitation",
            },
        )
    ).status_code == 403

    # 2. Official creates a pending scheme document
    create_resp = await client.post(
        "/v1/admin/documents",
        headers={"Authorization": f"Bearer {official_token}"},
        json={
            "title": "Jal Jeevan Mission O&M Manual",
            "source_url": "https://jaljeevanmission.gov.in/om-manual.pdf",
            "publisher": "Ministry of Jal Shakti",
            "language": "en",
            "sector": "water_sanitation",
        },
    )
    assert create_resp.status_code == 201
    doc = create_resp.json()
    doc_id = UUID(doc["id"])
    assert doc["status"] == "pending"
    assert doc["verified_at"] is None
    assert doc["verified_by"] is None

    # 3. Pending doc is visible in /admin/documents but hidden from public /schemes
    admin_list = await client.get(
        "/v1/admin/documents?status_filter=pending",
        headers={"Authorization": f"Bearer {official_token}"},
    )
    assert admin_list.status_code == 200
    assert any(item["id"] == str(doc_id) for item in admin_list.json()["items"])

    public_before = await client.get(
        "/v1/schemes",
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert public_before.status_code == 200
    assert all(item["id"] != str(doc_id) for item in public_before.json()["items"])
    assert (
        await client.get(
            f"/v1/schemes/{doc_id}",
            headers={"Authorization": f"Bearer {guest_token}"},
        )
    ).status_code == 404

    # 4. Official CANNOT self-verify a corpus document (strictly 403)
    official_verify = await client.post(
        f"/v1/admin/documents/{doc_id}/verify",
        headers={"Authorization": f"Bearer {official_token}"},
        json={"decision": "verified"},
    )
    assert official_verify.status_code == 403

    # 5. Verifier approves the document -> becomes visible on /v1/schemes and audit-logged
    verify_resp = await client.post(
        f"/v1/admin/documents/{doc_id}/verify",
        headers={"Authorization": f"Bearer {verifier_token}"},
        json={"decision": "verified", "note": "Checked against official DDWS portal."},
    )
    assert verify_resp.status_code == 200
    verified = verify_resp.json()
    assert verified["status"] == "verified"
    assert verified["verified_at"] is not None
    assert verified["verified_by"] == str(verifier_uid)

    public_after = await client.get(
        "/v1/schemes?sector=water_sanitation&language=en",
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert public_after.status_code == 200
    assert any(item["id"] == str(doc_id) for item in public_after.json()["items"])

    public_detail = await client.get(
        f"/v1/schemes/{doc_id}",
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert public_detail.status_code == 200
    assert public_detail.json()["title"] == "Jal Jeevan Mission O&M Manual"

    # 6. Verifier retires the document -> removed from public /schemes again
    retire_resp = await client.post(
        f"/v1/admin/documents/{doc_id}/verify",
        headers={"Authorization": f"Bearer {verifier_token}"},
        json={"decision": "retired", "note": "Superseded by 2027 edition."},
    )
    assert retire_resp.status_code == 200
    assert retire_resp.json()["status"] == "retired"

    public_retired = await client.get(
        "/v1/schemes",
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert all(item["id"] != str(doc_id) for item in public_retired.json()["items"])

    async with db_session_factory() as session:
        audits = (
            await session.scalars(
                select(AuditLog)
                .where(AuditLog.entity_id == doc_id)
                .order_by(AuditLog.created_at.asc())
            )
        ).all()
        assert [a.action for a in audits] == [
            "scheme_document_created",
            "scheme_document_verified",
            "scheme_document_retired",
        ]
