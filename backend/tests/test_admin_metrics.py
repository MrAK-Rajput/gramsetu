"""Real PostgreSQL integration tests for GET /v1/admin/metrics analytics & isolation."""

from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import Department, Grievance, Notice, ResidentProfile, SchemeDocument, User
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def _login_role(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    tenant_id: UUID,
    username: str,
    role: Role,
    pin: str = "4321",
) -> tuple[str, UUID]:
    uid = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=uid,
                tenant_id=tenant_id,
                username=username,
                pin_hash=hash_pin(pin),
                role=role.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid,
                tenant_id=tenant_id,
                display_name=username.title(),
                language="en",
            )
        )
        await session.commit()
    resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(tenant_id), "username": username, "pin": pin},
    )
    assert resp.status_code == 200
    return str(resp.json()["access_token"]), uid


async def test_admin_metrics_counts_resolution_time_tenant_isolation_and_rbac(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify /admin/metrics computes exact tenant-isolated counts, avg hours & blocks citizens."""
    off_alpha, alpha_uid = await _login_role(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="m_off_a", role=Role.OFFICIAL
    )
    res_alpha, _ = await _login_role(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="m_res_a", role=Role.RESIDENT
    )
    off_beta, beta_uid = await _login_role(
        client, db_session_factory, tenant_id=GP_BETA_ID, username="m_off_b", role=Role.OFFICIAL
    )

    now = datetime.now(UTC)
    async with db_session_factory() as session:
        dept = Department(
            id=uuid4(),
            tenant_id=GP_ALPHA_ID,
            name="Drinking Water & Sanitation",
            contact="Jal Desk",
        )
        session.add_all(
            [
                dept,
                Grievance(
                    tracking_id="GS-M-1",
                    client_uuid=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    reporter_id=alpha_uid,
                    channel="app",
                    category="water",
                    description="Open tap leak",
                    status="SUBMITTED",
                    created_at=now - timedelta(hours=10),
                    updated_at=now - timedelta(hours=10),
                ),
                Grievance(
                    tracking_id="GS-M-2",
                    client_uuid=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    reporter_id=alpha_uid,
                    channel="voice",
                    category="roads",
                    description="Fixed road",
                    status="RESOLVED",
                    created_at=now - timedelta(hours=24),
                    updated_at=now,
                ),
                Grievance(
                    tracking_id="GS-M-BETA",
                    client_uuid=uuid4(),
                    tenant_id=GP_BETA_ID,
                    reporter_id=beta_uid,
                    channel="app",
                    category="electricity",
                    description="Beta pole wire",
                    status="SUBMITTED",
                    created_at=now - timedelta(hours=5),
                    updated_at=now - timedelta(hours=5),
                ),
                Notice(
                    tenant_id=GP_ALPHA_ID,
                    category="water",
                    title="Active Notice",
                    body="Water supply tomorrow",
                    publish_at=now - timedelta(hours=1),
                    status="published",
                ),
                SchemeDocument(
                    title="Pending Test Doc",
                    source_url="https://example.gov.in/doc.pdf",
                    publisher="DDWS",
                    language="en",
                    sector="Water & Sanitation",
                    status="pending",
                ),
            ]
        )
        await session.commit()

    # Citizen & Guest denied 403
    res_deny = await client.get(
        "/v1/admin/metrics",
        headers={"Authorization": f"Bearer {res_alpha}"},
    )
    assert res_deny.status_code == 403

    # Alpha Official sees only Alpha data (2 grievances: 1 open, 1 resolved @ 24h)
    alpha_resp = await client.get(
        "/v1/admin/metrics",
        headers={"Authorization": f"Bearer {off_alpha}"},
    )
    assert alpha_resp.status_code == 200
    a = alpha_resp.json()
    assert a["tenant_id"] == str(GP_ALPHA_ID)
    assert a["total_grievances"] == 2
    assert a["open_grievances"] == 1
    assert a["resolved_grievances"] == 1
    assert a["avg_resolution_hours"] is not None
    assert 23.9 <= a["avg_resolution_hours"] <= 24.1
    assert a["by_category"] == {"water": 1, "roads": 1}
    assert a["active_notices"] == 1
    assert a["pending_corpus_documents"] >= 1
    assert len(a["departments"]) == 1

    # Beta Official sees strictly Beta counts (no Alpha leakage)
    beta_resp = await client.get(
        "/v1/admin/metrics",
        headers={"Authorization": f"Bearer {off_beta}"},
    )
    assert beta_resp.status_code == 200
    b = beta_resp.json()
    assert b["total_grievances"] == 1
    assert b["by_category"] == {"electricity": 1}
    assert b["avg_resolution_hours"] is None
