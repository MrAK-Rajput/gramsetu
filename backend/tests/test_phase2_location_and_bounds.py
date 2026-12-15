"""Phase 2 tests: tenant bbox discovery, location_label fallback, and PostGIS boundary checks."""

from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy import update
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.models.core import GramPanchayat
from tests.conftest import GP_ALPHA_ID


async def test_tenants_expose_bbox_and_enforce_grievance_bounds(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify GET /v1/tenants returns PostGIS bbox, rejects (65,55), and accepts location_label."""
    async with db_session_factory() as session:
        await session.execute(
            update(GramPanchayat)
            .where(GramPanchayat.id == GP_ALPHA_ID)
            .values(
                geo_boundary=(
                    "SRID=4326;MULTIPOLYGON(((80.6700 27.5600,80.6900 27.5600,"
                    "80.6900 27.5800,80.6700 27.5800,80.6700 27.5600)))"
                )
            )
        )
        await session.commit()

    tenants = (await client.get("/v1/tenants")).json()
    rampur = next(row for row in tenants if UUID(row["id"]) == GP_ALPHA_ID)
    assert rampur["bbox"] is not None
    assert abs(rampur["bbox"]["min_lat"] - 27.56) < 0.001
    assert abs(rampur["bbox"]["max_lon"] - 80.69) < 0.001

    reg = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": "bounds_user",
            "pin": "1234",
            "display_name": "Bounds User",
            "language": "en",
        },
    )
    assert reg.status_code == 201
    headers = {"Authorization": f"Bearer {reg.json()['access_token']}"}

    # Arbitrary out-of-area coordinates (65, 55) rejected with LOCATION_OUT_OF_BOUNDS
    bad_uuid = str(uuid4())
    rejected = await client.post(
        "/v1/grievances",
        headers={**headers, "Idempotency-Key": bad_uuid},
        json={
            "client_uuid": bad_uuid,
            "channel": "app",
            "category": "water",
            "description": "Arbitrary out-of-bounds probe",
            "latitude": 65.0,
            "longitude": 55.0,
        },
    )
    assert rejected.status_code == 422
    assert rejected.json()["error_code"] == "LOCATION_OUT_OF_BOUNDS"

    # Landmark/ward fallback without lat/lon succeeds cleanly
    fallback_uuid = str(uuid4())
    accepted = await client.post(
        "/v1/grievances",
        headers={**headers, "Idempotency-Key": fallback_uuid},
        json={
            "client_uuid": fallback_uuid,
            "channel": "app",
            "category": "water",
            "description": "Handpump broken near Primary School",
            "location_label": "Ward 2 - Near Primary School",
        },
    )
    assert accepted.status_code == 201
    assert accepted.json()["location_label"] == "Ward 2 - Near Primary School"
