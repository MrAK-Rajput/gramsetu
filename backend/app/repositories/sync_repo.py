"""PostgreSQL repository for transactional idempotent sync and receipt lookups."""

from datetime import UTC, datetime
from typing import Any
from uuid import UUID, uuid4

from fastapi import status
from geoalchemy2 import Geometry
from geoalchemy2.elements import WKTElement
from sqlalchemy import and_, cast, func, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import OFFICIAL_ROLES, Role
from app.core.errors import ProblemDetailError
from app.models.core import (
    AuditLog,
    ConsentLog,
    Department,
    DirectoryEntry,
    GramPanchayat,
    Grievance,
    GrievanceEmbedding,
    GrievanceEvent,
    InspectionTask,
    MediaAsset,
    Notice,
    PublicFeedCache,
    PublicWork,
    SchemeDocument,
    SyncReceipt,
    User,
)
from app.schemas.sync import (
    ConsentCreateRequest,
    ConsentCreateResponse,
    DeltaChangeItem,
    DeltaResource,
    GrievanceCreateRequest,
    GrievanceCreateResponse,
)
from app.services.ai_client import AiClassificationPrediction, AiTriageResult
from app.services.classifier_service import (
    classify_grievance_text,
    recommended_department_name,
)
from app.services.routing_service import compute_routing_decision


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
        ml_prediction: AiClassificationPrediction | None = None,
        triage_result: AiTriageResult | None = None,
        embedding_vector: list[float] | None = None,
        embedding_model: str = "local-bilingual-h768",
    ) -> tuple[GrievanceCreateResponse, bool]:
        """Create grievance + routing decision + embedding + sync_receipt atomically."""
        async with self._session_factory() as session:
            existing = await self._find_receipt(
                session, tenant_id=tenant_id, client_uuid=payload.client_uuid
            )
            if existing is not None:
                return GrievanceCreateResponse.model_validate(existing.response_json), True

            await self._validate_references(
                session, tenant_id=tenant_id, actor_id=actor_id, payload=payload
            )

            server_now = datetime.now(UTC)
            grievance_id = uuid4()
            tracking_id = _generate_tracking_id(server_now.year)
            resolved_operator_id = (
                payload.operator_id
                if payload.operator_id is not None
                else (actor_id if is_sahayak else None)
            )
            requested_category = payload.category.strip().lower()
            classified = classify_grievance_text(payload.description)
            if requested_category == "auto":
                if triage_result is not None:
                    resolved_category = triage_result.category
                    cls_conf = triage_result.confidence
                    cls_tag = triage_result.triage_provider
                elif ml_prediction is not None:
                    resolved_category = ml_prediction.category
                    cls_conf = ml_prediction.confidence
                    cls_tag = ml_prediction.classifier_version
                else:
                    resolved_category = classified.category
                    cls_conf = classified.confidence
                    cls_tag = "rule-v1"
            else:
                resolved_category = payload.category.strip()
                cls_conf = triage_result.confidence if triage_result else classified.confidence
                cls_tag = triage_result.triage_provider if triage_result else "explicit"
            target_dept_name = recommended_department_name(resolved_category)
            resolved_department_id = await session.scalar(
                select(Department.id).where(
                    Department.tenant_id == tenant_id,
                    Department.name == target_dept_name,
                )
            )
            transcript_status = (
                "PENDING" if payload.audio_asset_id is not None else "not_applicable"
            )
            point = (
                WKTElement(f"POINT({payload.longitude} {payload.latitude})", srid=4326)
                if payload.latitude is not None and payload.longitude is not None
                else None
            )

            routing = await compute_routing_decision(
                session,
                tenant_id=tenant_id,
                description=payload.description,
                channel=payload.channel,
                resolved_category=resolved_category,
                department_id=resolved_department_id,
                latitude=payload.latitude,
                longitude=payload.longitude,
                triage_result=triage_result,
                embedding_vector=embedding_vector,
                embedding_model=embedding_model,
                now=server_now,
            )
            initial_status = "ASSIGNED" if routing.auto_assigned else "SUBMITTED"

            grievance = Grievance(
                id=grievance_id,
                tracking_id=tracking_id,
                client_uuid=payload.client_uuid,
                tenant_id=tenant_id,
                reporter_id=actor_id,
                operator_id=resolved_operator_id,
                consent_log_id=payload.consent_log_id,
                channel=payload.channel,
                category=resolved_category,
                department_id=resolved_department_id,
                assignee_id=routing.assignee_id,
                description=payload.description.strip(),
                audio_asset_id=payload.audio_asset_id,
                media_asset_ids=[str(uid) for uid in payload.media_asset_ids],
                transcript_status=transcript_status,
                location=point,
                location_label=(
                    payload.location_label.strip()
                    if payload.location_label and payload.location_label.strip()
                    else None
                ),
                status=initial_status,
                priority=routing.priority,
                urgency_score=routing.urgency_score,
                sla_due_at=routing.sla_due_at,
                cluster_id=routing.cluster_id,
                triage_metadata_json=routing.triage_metadata,
                created_at=server_now,
                updated_at=server_now,
            )
            event_note = (
                f"Grievance submitted (auto-classified[{cls_tag}]: {resolved_category}, "
                f"conf={cls_conf}, priority={routing.priority})"
                if requested_category == "auto"
                else f"Grievance submitted (priority={routing.priority})"
            )
            records_to_add: list[Any] = [
                grievance,
                GrievanceEvent(
                    id=uuid4(),
                    tenant_id=tenant_id,
                    grievance_id=grievance_id,
                    from_status=None,
                    to_status="SUBMITTED",
                    actor_id=actor_id,
                    note=event_note,
                    created_at=server_now,
                ),
            ]
            if routing.auto_assigned and routing.assignee_id is not None:
                records_to_add.append(
                    GrievanceEvent(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        grievance_id=grievance_id,
                        from_status="SUBMITTED",
                        to_status="ASSIGNED",
                        actor_id=actor_id,
                        note=(
                            f"AI auto-forwarded to {target_dept_name} "
                            f"(responder {routing.assignee_id}, priority={routing.priority})"
                        ),
                        created_at=server_now,
                    )
                )
                records_to_add.append(
                    AuditLog(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        actor_id=actor_id,
                        action="grievance.auto_assign",
                        entity_type="grievance",
                        entity_id=grievance_id,
                        before_json=None,
                        after_json={
                            "status": "ASSIGNED",
                            "department_id": str(resolved_department_id),
                            "assignee_id": str(routing.assignee_id),
                            "priority": routing.priority,
                            "sla_due_at": routing.sla_due_at.isoformat(),
                        },
                        created_at=server_now,
                    )
                )
                if routing.priority == "urgent" or routing.cluster_size >= 3:
                    checklist_items = routing.triage_metadata.get("suggested_checklist", [])
                    records_to_add.append(
                        InspectionTask(
                            id=uuid4(),
                            tenant_id=tenant_id,
                            assignee_id=routing.assignee_id,
                            title=(
                                f"[{routing.priority.upper()}] Verify {tracking_id} "
                                f"({resolved_category})"
                            ),
                            location=point,
                            checklist_json={
                                "steps": checklist_items,
                                "grievance_id": str(grievance_id),
                            },
                            status="assigned",
                            due_at=routing.sla_due_at,
                            updated_at=server_now,
                        )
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
                category=resolved_category,
                department_id=resolved_department_id,
                assignee_id=routing.assignee_id,
                description=grievance.description,
                audio_asset_id=payload.audio_asset_id,
                media_asset_ids=list(payload.media_asset_ids),
                transcript_status=transcript_status,
                status=initial_status,
                priority=routing.priority,
                location_label=grievance.location_label,
                urgency_score=routing.urgency_score,
                sla_due_at=routing.sla_due_at,
                cluster_id=routing.cluster_id,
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
            records_to_add.append(receipt)
            if embedding_vector is not None and len(embedding_vector) == 768:
                records_to_add.append(
                    GrievanceEmbedding(
                        grievance_id=grievance_id,
                        tenant_id=tenant_id,
                        embedding_model=embedding_model,
                        vector=embedding_vector,
                    )
                )
            session.add_all(records_to_add)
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
        actor_id: UUID,
        payload: GrievanceCreateRequest,
    ) -> None:
        if payload.operator_id is not None:
            await self._assert_user_in_tenant(
                session, user_id=payload.operator_id, tenant_id=tenant_id
            )
        if payload.consent_log_id is not None:
            consent = (
                await session.execute(
                    select(ConsentLog).where(ConsentLog.id == payload.consent_log_id)
                )
            ).scalar_one_or_none()
            if consent is None or consent.tenant_id != tenant_id:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Consent Log Not Found",
                    detail="Referenced consent_log_id does not exist in this Gram Panchayat.",
                    error_type="https://gramsetu.local/problems/consent-not-found",
                )
            if actor_id not in {consent.user_id, consent.operator_id}:
                raise ProblemDetailError(
                    status_code=status.HTTP_403_FORBIDDEN,
                    title="Forbidden",
                    detail="You are not authorized to reference another user's consent record.",
                    error_type="https://gramsetu.local/problems/consent-ownership-denied",
                )
            withdrawn_audit = await session.scalar(
                select(AuditLog.id).where(
                    AuditLog.tenant_id == tenant_id,
                    AuditLog.entity_type == "consent_log",
                    AuditLog.entity_id == consent.id,
                    AuditLog.action == "dpdp_consent_withdrawn",
                )
            )
            if withdrawn_audit is not None or consent.mode == "withdrawn":
                raise ProblemDetailError(
                    status_code=status.HTTP_409_CONFLICT,
                    title="Consent Withdrawn",
                    detail="Referenced consent record has been withdrawn.",
                    error_type="https://gramsetu.local/problems/consent-withdrawn",
                )
        if payload.audio_asset_id is not None:
            media_row = (
                await session.execute(
                    select(MediaAsset.tenant_id, MediaAsset.owner_id).where(
                        MediaAsset.id == payload.audio_asset_id
                    )
                )
            ).one_or_none()
            if media_row is None or media_row[0] != tenant_id:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Media Asset Not Found",
                    detail="Referenced audio_asset_id does not exist in this Gram Panchayat.",
                    error_type="https://gramsetu.local/problems/media-not-found",
                )
            if media_row[1] != actor_id:
                raise ProblemDetailError(
                    status_code=status.HTTP_403_FORBIDDEN,
                    title="Forbidden",
                    detail="You do not own the referenced audio attachment.",
                    error_type="https://gramsetu.local/problems/media-ownership-denied",
                )
        if payload.media_asset_ids:
            unique_ids = list(dict.fromkeys(payload.media_asset_ids))
            found_rows = (
                await session.execute(
                    select(MediaAsset.id, MediaAsset.owner_id).where(
                        MediaAsset.tenant_id == tenant_id,
                        MediaAsset.id.in_(unique_ids),
                    )
                )
            ).all()
            if len(found_rows) != len(unique_ids):
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Media Asset Not Found",
                    detail="One or more media_asset_ids do not exist in this Gram Panchayat.",
                    error_type="https://gramsetu.local/problems/media-not-found",
                )
            if any(row[1] != actor_id for row in found_rows):
                raise ProblemDetailError(
                    status_code=status.HTTP_403_FORBIDDEN,
                    title="Forbidden",
                    detail="One or more media attachments belong to another user.",
                    error_type="https://gramsetu.local/problems/media-ownership-denied",
                )
        if payload.latitude is not None and payload.longitude is not None:
            point_geom = func.ST_SetSRID(
                func.ST_MakePoint(payload.longitude, payload.latitude), 4326
            )
            tenant_geom = cast(
                GramPanchayat.geo_boundary,
                Geometry(geometry_type="MULTIPOLYGON", srid=4326),
            )
            is_inside = await session.scalar(
                select(
                    func.ST_Covers(func.ST_Buffer(tenant_geom, 0.005), point_geom)
                ).where(
                    GramPanchayat.id == tenant_id,
                    GramPanchayat.geo_boundary.is_not(None),
                )
            )
            if is_inside is False:
                raise ProblemDetailError(
                    status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                    title="Location Outside Gram Panchayat Boundary",
                    detail=(
                        "Submitted coordinates lie outside this Gram Panchayat boundary. "
                        "Select your ward/landmark instead or recapture GPS on site."
                    ),
                    error_type="https://gramsetu.local/problems/location-out-of-bounds",
                    error_code="LOCATION_OUT_OF_BOUNDS",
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

    async def fetch_delta_changes(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID | None,
        role: Role,
        resource: DeltaResource,
        cursor_ts: datetime | None,
        cursor_id: UUID | None,
        limit: int,
    ) -> tuple[list[DeltaChangeItem], bool, datetime]:
        """Fetch incremental upserts and tombstones after `(cursor_ts, cursor_id)`."""
        server_now = datetime.now(UTC)
        async with self._session_factory() as session:
            if resource == "notices":
                rows = await self._fetch_rows(
                    session,
                    select(Notice).where(Notice.tenant_id == tenant_id),
                    Notice.updated_at,
                    Notice.id,
                    cursor_ts,
                    cursor_id,
                    limit,
                )
                items = [
                    DeltaChangeItem(
                        id=r.id,
                        resource="notices",
                        tombstone=(
                            r.status != "published"
                            or (r.expires_at is not None and r.expires_at <= server_now)
                        ),
                        updated_at=r.updated_at,
                        payload={
                            "tenant_id": str(r.tenant_id),
                            "category": r.category,
                            "title": r.title_en or r.title,
                            "title_en": r.title_en,
                            "title_hi": r.title_hi,
                            "body": r.body_en or r.body,
                            "body_en": r.body_en,
                            "body_hi": r.body_hi,
                            "audio_asset_id": str(r.audio_asset_id) if r.audio_asset_id else None,
                            "publish_at": r.publish_at.isoformat(),
                            "expires_at": r.expires_at.isoformat() if r.expires_at else None,
                            "status": r.status,
                        },
                    )
                    for r in rows[:limit]
                ]
                return items, len(rows) > limit, server_now

            if resource == "directory":
                rows = await self._fetch_rows(
                    session,
                    select(DirectoryEntry).where(DirectoryEntry.tenant_id == tenant_id),
                    DirectoryEntry.updated_at,
                    DirectoryEntry.id,
                    cursor_ts,
                    cursor_id,
                    limit,
                )
                items = [
                    DeltaChangeItem(
                        id=r.id,
                        resource="directory",
                        tombstone=False,
                        updated_at=r.updated_at,
                        payload={
                            "tenant_id": str(r.tenant_id),
                            "name": r.name,
                            "role_type": r.role_type,
                            "contact": r.contact,
                        },
                    )
                    for r in rows[:limit]
                ]
                return items, len(rows) > limit, server_now

            if resource == "works":
                rows = await self._fetch_rows(
                    session,
                    select(PublicWork).where(PublicWork.tenant_id == tenant_id),
                    PublicWork.updated_at,
                    PublicWork.id,
                    cursor_ts,
                    cursor_id,
                    limit,
                )
                items = [
                    DeltaChangeItem(
                        id=r.id,
                        resource="works",
                        tombstone=False,
                        updated_at=r.updated_at,
                        payload={
                            "tenant_id": str(r.tenant_id),
                            "title": r.title,
                            "status": r.status,
                            "budget_text": r.budget_text,
                        },
                    )
                    for r in rows[:limit]
                ]
                return items, len(rows) > limit, server_now

            if resource == "schemes":
                rows = await self._fetch_rows(
                    session,
                    select(SchemeDocument),
                    SchemeDocument.updated_at,
                    SchemeDocument.id,
                    cursor_ts,
                    cursor_id,
                    limit,
                )
                items = [
                    DeltaChangeItem(
                        id=r.id,
                        resource="schemes",
                        tombstone=(r.status not in {"approved", "verified"}),
                        updated_at=r.updated_at,
                        payload={
                            "title": r.title,
                            "source_url": r.source_url,
                            "publisher": r.publisher,
                            "language": r.language,
                            "sector": r.sector,
                            "verified_at": r.verified_at.isoformat() if r.verified_at else None,
                            "status": r.status,
                        },
                    )
                    for r in rows[:limit]
                ]
                return items, len(rows) > limit, server_now

            if resource == "feeds":
                rows = await self._fetch_rows(
                    session,
                    select(PublicFeedCache).where(PublicFeedCache.tenant_id == tenant_id),
                    PublicFeedCache.fetched_at,
                    PublicFeedCache.id,
                    cursor_ts,
                    cursor_id,
                    limit,
                )
                items = [
                    DeltaChangeItem(
                        id=r.id,
                        resource="feeds",
                        tombstone=(r.expires_at is not None and r.expires_at <= server_now),
                        updated_at=r.fetched_at,
                        payload={
                            "tenant_id": str(r.tenant_id),
                            "source_type": r.source_type,
                            "payload_json": r.payload_json,
                            "fetched_at": r.fetched_at.isoformat(),
                            "expires_at": r.expires_at.isoformat() if r.expires_at else None,
                        },
                    )
                    for r in rows[:limit]
                ]
                return items, len(rows) > limit, server_now

            if resource == "grievances":
                if role == Role.GUEST or user_id is None:
                    return [], False, server_now
                stmt = select(Grievance).where(Grievance.tenant_id == tenant_id)
                if role == Role.SAHAYAK:
                    stmt = stmt.where(
                        or_(Grievance.reporter_id == user_id, Grievance.operator_id == user_id)
                    )
                elif role not in OFFICIAL_ROLES:
                    stmt = stmt.where(Grievance.reporter_id == user_id)
                rows = await self._fetch_rows(
                    session, stmt, Grievance.updated_at, Grievance.id, cursor_ts, cursor_id, limit
                )
                items = [
                    DeltaChangeItem(
                        id=r.id,
                        resource="grievances",
                        tombstone=False,
                        updated_at=r.updated_at,
                        payload={
                            "client_uuid": str(r.client_uuid),
                            "tracking_id": r.tracking_id,
                            "category": r.category,
                            "status": r.status,
                            "priority": r.priority,
                            "transcript_status": r.transcript_status,
                            "media_asset_ids": r.media_asset_ids,
                        },
                    )
                    for r in rows[:limit]
                ]
                return items, len(rows) > limit, server_now

            if role == Role.GUEST or user_id is None or (
                role != Role.FIELD_WORKER and role not in OFFICIAL_ROLES
            ):
                return [], False, server_now
            stmt_tasks = select(InspectionTask).where(InspectionTask.tenant_id == tenant_id)
            if role == Role.FIELD_WORKER:
                stmt_tasks = stmt_tasks.where(InspectionTask.assignee_id == user_id)
            rows = await self._fetch_rows(
                session,
                stmt_tasks,
                InspectionTask.updated_at,
                InspectionTask.id,
                cursor_ts,
                cursor_id,
                limit,
            )
            items = [
                DeltaChangeItem(
                    id=r.id,
                    resource="inspection_tasks",
                    tombstone=False,
                    updated_at=r.updated_at,
                    payload={
                        "tenant_id": str(r.tenant_id),
                        "assignee_id": str(r.assignee_id),
                        "title": r.title,
                        "status": r.status,
                        "due_at": r.due_at.isoformat() if r.due_at else None,
                    },
                )
                for r in rows[:limit]
            ]
            return items, len(rows) > limit, server_now

    async def _fetch_rows(
        self,
        session: AsyncSession,
        base_stmt: Any,
        ts_col: Any,
        id_col: Any,
        cursor_ts: datetime | None,
        cursor_id: UUID | None,
        limit: int,
    ) -> list[Any]:
        stmt = base_stmt
        if cursor_ts is not None and cursor_id is not None:
            stmt = stmt.where(
                or_(
                    ts_col > cursor_ts,
                    and_(ts_col == cursor_ts, id_col > cursor_id),
                )
            )
        stmt = stmt.order_by(ts_col.asc(), id_col.asc()).limit(limit + 1)
        return list((await session.execute(stmt)).scalars().all())
