"""Real PostgreSQL+PostGIS integration tests verifying data/seed/ datasets & idempotency."""

from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.services.seed_loader import default_seed_dir, seed_database_from_dir
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def test_synthetic_seed_loader_is_idempotent_and_serves_both_gps(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Loading data/seed/ twice inserts once, handles expiry, and isolates both synthetic GPs."""
    seed_dir = default_seed_dir()
    first = await seed_database_from_dir(db_session_factory, seed_dir=seed_dir)
    assert first.departments == 5
    assert first.users == 8
    assert first.notices == 5
    assert first.directory_entries == 5
    assert first.public_works == 3
    assert first.feeds == 6
    assert first.grievances == 2
    assert first.inspection_tasks == 1

    # Second run must insert zero duplicates
    second = await seed_database_from_dir(db_session_factory, seed_dir=seed_dir)
    assert second.panchayats == 0
    assert second.departments == 0
    assert second.users == 0
    assert second.notices == 0
    assert second.directory_entries == 0
    assert second.public_works == 0
    assert second.feeds == 0
    assert second.grievances == 0
    assert second.inspection_tasks == 0

    # Verify Rampur resident login + active notices (excluding expired seed item)
    alpha_login = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(GP_ALPHA_ID), "username": "sita_devi", "pin": "1234"},
    )
    assert alpha_login.status_code == 200
    alpha_headers = {"Authorization": f"Bearer {alpha_login.json()['access_token']}"}

    alpha_notices = await client.get("/v1/notices", headers=alpha_headers)
    assert alpha_notices.status_code == 200
    # Rampur has 2 active + 1 pre-expired seed notice; only the 2 active notices should appear
    assert len(alpha_notices.json()["items"]) == 2
    assert all("समाप्त" not in n["title"] for n in alpha_notices.json()["items"])

    alpha_dir = await client.get("/v1/directory", headers=alpha_headers)
    assert alpha_dir.status_code == 200
    assert len(alpha_dir.json()["items"]) == 3
    assert alpha_dir.json()["items"][0]["latitude"] is not None

    alpha_charter = await client.get("/v1/charter", headers=alpha_headers)
    assert alpha_charter.status_code == 200
    assert alpha_charter.json()["from_cache"] is True
    assert len(alpha_charter.json()["services"]) == 3

    # Verify Kishanpur GP resident sees strictly Kishanpur data (cross-tenant isolation)
    beta_login = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(GP_BETA_ID), "username": "rekha_beta", "pin": "1234"},
    )
    assert beta_login.status_code == 200
    beta_headers = {"Authorization": f"Bearer {beta_login.json()['access_token']}"}

    beta_notices = await client.get("/v1/notices", headers=beta_headers)
    assert beta_notices.status_code == 200
    assert len(beta_notices.json()["items"]) == 2
    assert all(n["tenant_id"] == str(GP_BETA_ID) for n in beta_notices.json()["items"])
