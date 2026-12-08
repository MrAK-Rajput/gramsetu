"""Integration tests for Alembic migrations, core schema, PostGIS, and pgvector."""

from uuid import uuid4

import pytest
from sqlalchemy import func, select, text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import (
    AuditLog,
    Grievance,
    GrievanceEmbedding,
    SyncReceipt,
    User,
)
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID

EXPECTED_TABLES = {
    "gram_panchayat",
    "user",
    "resident_profile",
    "consent_log",
    "media_asset",
    "notice",
    "directory_entry",
    "public_work",
    "public_feed_cache",
    "scheme_document",
    "department",
    "grievance",
    "grievance_event",
    "grievance_embedding",
    "inspection_task",
    "inspection_report",
    "sync_receipt",
    "audit_log",
}


async def test_core_tables_and_extensions_exist(
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify Alembic created all 18 core tables plus PostGIS and pgvector extensions."""
    async with db_session_factory() as session:
        ext_rows: list[str] = list(
            (
                await session.execute(
                    text(
                        "SELECT extname FROM pg_extension "
                        "WHERE extname IN ('postgis', 'vector')"
                    )
                )
            )
            .scalars()
            .all()
        )
        assert set(ext_rows) == {"postgis", "vector"}

        table_rows: list[str] = list(
            (
                await session.execute(
                    text(
                        "SELECT tablename FROM pg_tables "
                        "WHERE schemaname = 'public' AND tablename <> 'spatial_ref_sys'"
                    )
                )
            )
            .scalars()
            .all()
        )
        assert EXPECTED_TABLES.issubset(set(table_rows))


async def test_sync_receipt_and_grievance_idempotency_constraints(
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Unique `(tenant_id, client_uuid)` enforces idempotency across retries per tenant."""
    shared_client_uuid = uuid4()
    async with db_session_factory() as session:
        user_a = User(
            tenant_id=GP_ALPHA_ID,
            username="ramesh",
            pin_hash=hash_pin("1234"),
            role=Role.RESIDENT.value,
        )
        session.add(user_a)
        await session.flush()

        g1 = Grievance(
            tracking_id="GS-ALPHA-0001",
            client_uuid=shared_client_uuid,
            tenant_id=GP_ALPHA_ID,
            reporter_id=user_a.id,
            channel="voice",
            category="water",
            description="Handpump broken in ward 2",
        )
        r1 = SyncReceipt(
            tenant_id=GP_ALPHA_ID,
            client_uuid=shared_client_uuid,
            entity_type="grievance",
            server_id=uuid4(),
            response_json={"tracking_id": "GS-ALPHA-0001"},
        )
        session.add_all([g1, r1])
        await session.commit()

        dup_receipt = SyncReceipt(
            tenant_id=GP_ALPHA_ID,
            client_uuid=shared_client_uuid,
            entity_type="grievance",
            server_id=uuid4(),
            response_json={"tracking_id": "GS-ALPHA-0001"},
        )
        session.add(dup_receipt)
        with pytest.raises(IntegrityError):
            await session.commit()
        await session.rollback()

        # Different tenant can use an independent client_uuid space safely
        other_tenant_receipt = SyncReceipt(
            tenant_id=GP_BETA_ID,
            client_uuid=shared_client_uuid,
            entity_type="grievance",
            server_id=uuid4(),
            response_json={"tracking_id": "GS-BETA-0001"},
        )
        session.add(other_tenant_receipt)
        await session.commit()


async def test_postgis_spatial_radius_and_pgvector_cosine_queries(
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify PostGIS `ST_DWithin` geography query and `pgvector` cosine distance ordering."""
    async with db_session_factory() as session:
        reporter = User(
            tenant_id=GP_ALPHA_ID,
            username="kavita",
            pin_hash=hash_pin("2468"),
            role=Role.RESIDENT.value,
        )
        session.add(reporter)
        await session.flush()

        near_grievance = Grievance(
            tracking_id="GS-ALPHA-0010",
            client_uuid=uuid4(),
            tenant_id=GP_ALPHA_ID,
            reporter_id=reporter.id,
            channel="text",
            category="water",
            description="Pipeline leak near primary school",
            location="SRID=4326;POINT(80.6800 27.5700)",
        )
        far_grievance = Grievance(
            tracking_id="GS-ALPHA-0011",
            client_uuid=uuid4(),
            tenant_id=GP_ALPHA_ID,
            reporter_id=reporter.id,
            channel="text",
            category="sanitation",
            description="Drainage blocked on highway",
            location="SRID=4326;POINT(80.9000 27.8000)",
        )
        session.add_all([near_grievance, far_grievance])
        await session.flush()

        vec_match = [1.0] + [0.0] * 767
        vec_other = [0.0, 1.0] + [0.0] * 766
        session.add_all(
            [
                GrievanceEmbedding(
                    grievance_id=near_grievance.id,
                    tenant_id=GP_ALPHA_ID,
                    vector=vec_match,
                ),
                GrievanceEmbedding(
                    grievance_id=far_grievance.id,
                    tenant_id=GP_ALPHA_ID,
                    vector=vec_other,
                ),
            ]
        )
        session.add(
            AuditLog(
                tenant_id=GP_ALPHA_ID,
                actor_id=reporter.id,
                action="grievance.created",
                entity_type="grievance",
                entity_id=near_grievance.id,
                before_json=None,
                after_json={"status": "SUBMITTED"},
            )
        )
        await session.commit()

        # Spatial radius check: 1000 meters around (80.6805, 27.5705) finds only near_grievance
        center = func.ST_GeogFromText("SRID=4326;POINT(80.6805 27.5705)")
        spatial_stmt = select(Grievance.tracking_id).where(
            Grievance.tenant_id == GP_ALPHA_ID,
            func.ST_DWithin(Grievance.location, center, 1000.0),
        )
        nearby = (await session.scalars(spatial_stmt)).all()
        assert list(nearby) == ["GS-ALPHA-0010"]

        # pgvector cosine distance ordering returns near_grievance first
        query_vec = [0.99, 0.01] + [0.0] * 766
        vector_stmt = (
            select(GrievanceEmbedding.grievance_id)
            .where(GrievanceEmbedding.tenant_id == GP_ALPHA_ID)
            .order_by(GrievanceEmbedding.vector.cosine_distance(query_vec))
        )
        ordered_ids = (await session.scalars(vector_stmt)).all()
        assert ordered_ids[0] == near_grievance.id
