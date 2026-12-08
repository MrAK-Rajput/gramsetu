"""PostgreSQL repository for transactional idempotent sync and receipt lookups."""

from datetime import UTC, datetime
from typing import Any
from uuid import UUID, uuid4

from fastapi import status
from geoalchemy2.elements import WKTElement
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.errors import ProblemDetailError
from app.models.core import ConsentLog, Grievance, GrievanceEvent, MediaAsset, SyncReceipt, User
from app.schemas.sync import (
    ConsentCreateRequest,
    ConsentCreateResponse,
    GrievanceCreateRequest,
    GrievanceCreateResponse,
)


def _generate_tracking_id(year: int) -> str:
    return f"GS-{year}-{uuid4().hex[:8].upper()}"


class SqlAlchemySyncRepository:
    """Async PostgreSQL repository enforcing single-transaction idempotency receipts."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    async def get_receipt(
        self,
        *,
        tenant_id: UUID,
        client_uuid: UUID,
    ) -> SyncReceipt | None:
        """Fetch an existing sync_receipt scoped to tenant_id and client_uuid."""
        async with self._session_factory() as session:
            return await self._find_receipt(session, tenant_id=tenant_id, client_uuid=client_uuid)

    async def store_batch_receipt(
        self,
        *,
        tenant_id: UUID,
        batch_uuid: UUID,
        response_json: dict[str, Any],
    ) -> None:
        """Persist a top-level batch receipt ignoring concurrent duplicate writes."""
        async with self._session_factory() as session:
            existing = await self._find_receipt(
                session, tenant_id=tenant_id, client_uuid=batch_uuid
            )
            if existing is not None:
                return
            session.add(
                SyncReceipt(
                    id=uuid4(),
                    tenant_id=tenant_id,
                    client_uuid=batch_uuid,
                    entity_type="sync_batch",
                    server_id=batch_uuid,
                    response_json=response_json,
                )
            )
            try:
                await session.commit()
            except IntegrityError:
                await session.rollback()

    async def create_grievance_idempotent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        is_sahayak: bool,
        payload: GrievanceCreateRequest,
    ) -> tuple[GrievanceCreateResponse, bool]:
        """Create grievance + initial event + sync_receipt atomically, or return replay."""
        async with self._session_factory() as session:
            existing = await self._find_receipt(
                session, tenant_id=tenant_id, client_uuid=payload.client_uuid
            )
            if existing is not None:
                return GrievanceCreateResponse.model_validate(existing.response_json), True

            await self._validate_references(session, tenant_id=tenant_id, payload=payload)

            server_now = datetime.now(UTC)
            grievance_id = uuid4()
            tracking_id = _generate_tracking_id(server_now.year)
            resolved_operator_id = (
                payload.operator_id
                if payload.operator_id is not None
                else (actor_id if is_sahayak else None)
            )
            transcript_status = (
                "PENDING" if payload.audio_asset_id is not None else "not_applicable"
            )
            point = (
                WKTElement(f"POINT({payload.longitude} {payload.latitude})", srid=4326)
                if payload.latitude is not None and payload.longitude is not None
                else None
            )

            grievance = Grievance(
                id=grievance_id,
                tracking_id=tracking_id,
                client_uuid=payload.client_uuid,
                tenant_id=tenant_id,
                reporter_id=actor_id,
                operator_id=resolved_operator_id,
                consent_log_id=payload.consent_log_id,
                channel=payload.channel,
                category=payload.category,
                description=payload.description.strip(),
                audio_asset_id=payload.audio_asset_id,
                transcript_status=transcript_status,
                location=point,
                status="SUBMITTED",
                priority="normal",
                created_at=server_now,
                updated_at=server_now,
            )
            initial_event = GrievanceEvent(
                id=uuid4(),
                tenant_id=tenant_id,
                grievance_id=grievance_id,
                from_status=None,
                to_status="SUBMITTED",
                actor_id=actor_id,
                note="Grievance submitted",
                created_at=server_now,
            )
            response_model = GrievanceCreateResponse(
                id=grievance_id,
                client_uuid=payload.client_uuid,
                tracking_id=tracking_id,
                tenant_id=tenant_id,
                reporter_id=actor_id,
                operator_id=resolved_operator_id,
                consent_log_id=payload.consent_log_id,
                channel=payload.channel,
                category=payload.category,
                description=grievance.description,
                audio_asset_id=payload.audio_asset_id,
                transcript_status=transcript_status,
                status="SUBMITTED",
                priority="normal",
                created_at=server_now,
                updated_at=server_now,
            )
            receipt = SyncReceipt(
                id=uuid4(),
                tenant_id=tenant_id,
                client_uuid=payload.client_uuid,
                entity_type="grievance",
                server_id=grievance_id,
                response_json=response_model.model_dump(mode="json"),
                created_at=server_now,
            )

            session.add_all([grievance, initial_event, receipt])
            try:
                await session.commit()
                return response_model, False
            except IntegrityError:
                await session.rollback()
                replay = await self._find_receipt(
                    session, tenant_id=tenant_id, client_uuid=payload.client_uuid
                )
                if replay is not None:
                    return GrievanceCreateResponse.model_validate(replay.response_json), True
                raise

    async def create_consent_idempotent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        payload: ConsentCreateRequest,
    ) -> tuple[ConsentCreateResponse, bool]:
        """Create consent_log + sync_receipt atomically, or return stored replay."""
        async with self._session_factory() as session:
            existing = await self._find_receipt(
                session, tenant_id=tenant_id, client_uuid=payload.client_uuid
            )
            if existing is not None:
                return ConsentCreateResponse.model_validate(existing.response_json), True

            if payload.operator_id is not None:
                await self._assert_user_in_tenant(
                    session, user_id=payload.operator_id, tenant_id=tenant_id
                )

            server_now = datetime.now(UTC)
            consent_id = uuid4()
            consent = ConsentLog(
                id=consent_id,
                tenant_id=tenant_id,
                user_id=actor_id,
                beneficiary_id=payload.beneficiary_id,
                purpose=payload.purpose.strip(),
                mode=payload.mode,
                operator_id=payload.operator_id,
                created_at=server_now,
            )
            response_model = ConsentCreateResponse(
                id=consent_id,
                client_uuid=payload.client_uuid,
                tenant_id=tenant_id,
                user_id=actor_id,
                beneficiary_id=payload.beneficiary_id,
                operator_id=payload.operator_id,
                purpose=consent.purpose,
                mode=payload.mode,
                created_at=server_now,
            )
            receipt = SyncReceipt(
                id=uuid4(),
                tenant_id=tenant_id,
                client_uuid=payload.client_uuid,
                entity_type="consent",
                server_id=consent_id,
                response_json=response_model.model_dump(mode="json"),
                created_at=server_now,
            )
            session.add_all([consent, receipt])
            try:
                await session.commit()
                return response_model, False
            except IntegrityError:
                await session.rollback()
                replay = await self._find_receipt(
                    session, tenant_id=tenant_id, client_uuid=payload.client_uuid
                )
                if replay is not None:
                    return ConsentCreateResponse.model_validate(replay.response_json), True
                raise

    async def _find_receipt(
        self,
        session: AsyncSession,
        *,
        tenant_id: UUID,
        client_uuid: UUID,
    ) -> SyncReceipt | None:
        stmt = select(SyncReceipt).where(
            SyncReceipt.tenant_id == tenant_id,
            SyncReceipt.client_uuid == client_uuid,
        )
        return (await session.execute(stmt)).scalar_one_or_none()

    async def _validate_references(
        self,
        session: AsyncSession,
        *,
        tenant_id: UUID,
        payload: GrievanceCreateRequest,
    ) -> None:
        if payload.operator_id is not None:
            await self._assert_user_in_tenant(
                session, user_id=payload.operator_id, tenant_id=tenant_id
            )
        if payload.consent_log_id is not None:
            consent_tenant = (
                await session.execute(
                    select(ConsentLog.tenant_id).where(ConsentLog.id == payload.consent_log_id)
                )
            ).scalar_one_or_none()
            if consent_tenant != tenant_id:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Consent Log Not Found",
                    detail="Referenced consent_log_id does not exist in this Gram Panchayat.",
                    error_type="https://gramsetu.local/problems/consent-not-found",
                )
        if payload.audio_asset_id is not None:
            media_tenant = (
                await session.execute(
                    select(MediaAsset.tenant_id).where(MediaAsset.id == payload.audio_asset_id)
                )
            ).scalar_one_or_none()
            if media_tenant != tenant_id:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Media Asset Not Found",
                    detail="Referenced audio_asset_id does not exist in this Gram Panchayat.",
                    error_type="https://gramsetu.local/problems/media-not-found",
                )

    async def _assert_user_in_tenant(
        self,
        session: AsyncSession,
        *,
        user_id: UUID,
        tenant_id: UUID,
    ) -> None:
        user_tenant = (
            await session.execute(select(User.tenant_id).where(User.id == user_id))
        ).scalar_one_or_none()
        if user_tenant != tenant_id:
            raise ProblemDetailError(
                status_code=status.HTTP_404_NOT_FOUND,
                title="Operator Not Found",
                detail="Referenced operator_id does not exist in this Gram Panchayat.",
                error_type="https://gramsetu.local/problems/operator-not-found",
            )
