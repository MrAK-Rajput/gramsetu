"""PostgreSQL+PostGIS repository for grievance lifecycle, timelines, and idempotent mutations."""

import re
from datetime import UTC, datetime, timedelta
from typing import Any
from uuid import UUID, uuid4

from fastapi import status
from geoalchemy2 import Geometry
from sqlalchemy import cast, func, literal_column, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import OFFICIAL_ROLES, Role
from app.core.errors import ProblemDetailError
from app.models.core import (
    AuditLog,
    Department,
    Grievance,
    GrievanceEmbedding,
    GrievanceEvent,
    Notice,
    SchemeDocument,
    SyncReceipt,
    User,
)
from app.schemas.grievance import (
    AdminMetricsResponse,
    DepartmentSummaryItem,
    DuplicateCandidateItem,
    DuplicateCheckRequest,
    DuplicateCheckResponse,
    GrievanceAssignRequest,
    GrievanceEventListResponse,
    GrievanceEventResponse,
    GrievanceFeedbackRequest,
    GrievanceReopenRequest,
    GrievanceStatusUpdateRequest,
    GrievanceSummaryResponse,
    GrievanceVerifyRequest,
    PublicGrievanceTrackingResponse,
    PublicTrackingEventResponse,
)

ALLOWED_STATUS_TRANSITIONS: dict[str, frozenset[str]] = {
    "SUBMITTED": frozenset({"ASSIGNED", "IN_PROGRESS"}),
    "ASSIGNED": frozenset({"IN_PROGRESS", "RESOLVED"}),
    "IN_PROGRESS": frozenset({"RESOLVED"}),
    "RESOLVED": frozenset({"VERIFIED_CLOSED", "REOPENED"}),
    "VERIFIED_CLOSED": frozenset({"REOPENED"}),
    "REOPENED": frozenset({"ASSIGNED", "IN_PROGRESS", "RESOLVED"}),
}


def _snapshot(grievance: Grievance) -> dict[str, Any]:
    return {
        "id": str(grievance.id),
        "tracking_id": grievance.tracking_id,
        "tenant_id": str(grievance.tenant_id),
        "department_id": str(grievance.department_id) if grievance.department_id else None,
        "status": grievance.status,
        "priority": grievance.priority,
    }


def _to_summary(
    grievance: Grievance,
    lat: float | None,
    lon: float | None,
) -> GrievanceSummaryResponse:
    return GrievanceSummaryResponse(
        id=grievance.id,
        tracking_id=grievance.tracking_id,
        client_uuid=grievance.client_uuid,
        tenant_id=grievance.tenant_id,
        reporter_id=grievance.reporter_id,
        operator_id=grievance.operator_id,
        consent_log_id=grievance.consent_log_id,
        channel=grievance.channel,
        category=grievance.category,
        department_id=grievance.department_id,
        description=grievance.description,
        audio_asset_id=grievance.audio_asset_id,
        media_asset_ids=[UUID(raw) for raw in grievance.media_asset_ids],
        transcript_status=grievance.transcript_status,
        status=grievance.status,
        priority=grievance.priority,
        latitude=lat,
        longitude=lon,
        created_at=grievance.created_at,
        updated_at=grievance.updated_at,
    )


_DUP_STOPWORDS: frozenset[str] = frozenset(
    {
        "the",
        "is",
        "are",
        "in",
        "at",
        "of",
        "and",
        "or",
        "for",
        "to",
        "near",
        "not",
        "since",
        "with",
        "on",
        "a",
        "an",
        "है",
        "हैं",
        "का",
        "की",
        "के",
        "में",
        "से",
        "को",
        "नहीं",
        "और",
        "पर",
        "पास",
    }
)


def _content_tokens(text: str) -> set[str]:
    raw_tokens = re.findall(r"[a-z0-9\u0900-\u097F]+", text.lower())
    filtered = {tok for tok in raw_tokens if len(tok) >= 2 and tok not in _DUP_STOPWORDS}
    return filtered or {tok for tok in raw_tokens if tok}


def _text_similarity(query_tokens: set[str], candidate_text: str) -> float:
    cand_tokens = _content_tokens(candidate_text)
    if not query_tokens or not cand_tokens:
        return 0.0
    overlap = len(query_tokens & cand_tokens)
    if overlap == 0:
        return 0.0
    union = len(query_tokens | cand_tokens)
    jaccard = overlap / union
    containment = overlap / min(len(query_tokens), len(cand_tokens))
    return round(0.6 * jaccard + 0.4 * containment, 2)


class SqlAlchemyGrievanceRepository:
    """Async repository managing grievance queries, timelines, assignments, and idempotent ops."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    async def find_department_id_by_name(
        self,
        *,
        tenant_id: UUID,
        department_name: str,
    ) -> UUID | None:
        """Look up a tenant-scoped department UUID by canonical name."""
        async with self._session_factory() as session:
            return await session.scalar(
                select(Department.id).where(
                    Department.tenant_id == tenant_id,
                    Department.name == department_name,
                )
            )

    async def get_admin_metrics(self, *, tenant_id: UUID) -> AdminMetricsResponse:
        """Compute tenant-scoped grievance counts, resolution time, notices, and departments."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            grievances = (
                await session.scalars(
                    select(Grievance).where(Grievance.tenant_id == tenant_id)
                )
            ).all()
            by_status: dict[str, int] = {}
            by_category: dict[str, int] = {}
            resolution_hours: list[float] = []
            resolved_count = 0
            verified_closed_count = 0

            for g in grievances:
                by_status[g.status] = by_status.get(g.status, 0) + 1
                by_category[g.category] = by_category.get(g.category, 0) + 1
                if g.status == "RESOLVED":
                    resolved_count += 1
                elif g.status == "VERIFIED_CLOSED":
                    verified_closed_count += 1
                if g.status in {"RESOLVED", "VERIFIED_CLOSED"}:
                    delta_hours = max(0.0, (g.updated_at - g.created_at).total_seconds() / 3600.0)
                    resolution_hours.append(delta_hours)

            total = len(grievances)
            open_count = total - resolved_count - verified_closed_count
            avg_hours = (
                round(sum(resolution_hours) / len(resolution_hours), 2)
                if resolution_hours
                else None
            )

            active_notices = (
                await session.scalar(
                    select(func.count(Notice.id)).where(
                        Notice.tenant_id == tenant_id,
                        Notice.status == "published",
                        Notice.publish_at <= now,
                        or_(Notice.expires_at.is_(None), Notice.expires_at > now),
                    )
                )
                or 0
            )
            pending_docs = (
                await session.scalar(
                    select(func.count(SchemeDocument.id)).where(
                        SchemeDocument.status == "pending"
                    )
                )
                or 0
            )
            depts = (
                await session.scalars(
                    select(Department)
                    .where(Department.tenant_id == tenant_id)
                    .order_by(Department.name.asc())
                )
            ).all()
            return AdminMetricsResponse(
                tenant_id=tenant_id,
                total_grievances=total,
                open_grievances=open_count,
                resolved_grievances=resolved_count,
                verified_closed_grievances=verified_closed_count,
                avg_resolution_hours=avg_hours,
                by_status=by_status,
                by_category=by_category,
                active_notices=int(active_notices),
                pending_corpus_documents=int(pending_docs),
                departments=[
                    DepartmentSummaryItem(id=d.id, name=d.name, contact=d.contact) for d in depts
                ],
                server_time=now,
            )

    async def find_duplicate_candidates(
        self,
        *,
        tenant_id: UUID,
        payload: DuplicateCheckRequest,
        query_vector: list[float] | None = None,
    ) -> DuplicateCheckResponse:
        """Find nearby/similar open grievances via PostGIS ST_DWithin + pgvector + text."""
        cutoff = datetime.now(UTC) - timedelta(days=payload.window_days)
        query_tokens = _content_tokens(payload.description)
        category_filter = (
            payload.category.strip().lower()
            if payload.category and payload.category.strip().lower() != "auto"
            else None
        )
        has_gps = payload.latitude is not None and payload.longitude is not None
        cos_expr: Any = (
            1.0 - GrievanceEmbedding.vector.cosine_distance(query_vector)
            if query_vector is not None
            else literal_column("NULL")
        )

        async with self._session_factory() as session:
            if has_gps:
                center = func.ST_GeogFromText(
                    f"SRID=4326;POINT({payload.longitude} {payload.latitude})"
                )
                dist_expr = func.ST_Distance(Grievance.location, center)
                stmt = select(Grievance, dist_expr, cos_expr)
                if query_vector is not None:
                    stmt = stmt.outerjoin(
                        GrievanceEmbedding, GrievanceEmbedding.grievance_id == Grievance.id
                    )
                stmt = stmt.where(
                    Grievance.tenant_id == tenant_id,
                    Grievance.status != "VERIFIED_CLOSED",
                    Grievance.created_at >= cutoff,
                    Grievance.location.is_not(None),
                    func.ST_DWithin(Grievance.location, center, float(payload.radius_meters)),
                )
                if category_filter is not None:
                    stmt = stmt.where(Grievance.category == category_filter)
                stmt = stmt.order_by(dist_expr.asc()).limit(25)
                rows = (await session.execute(stmt)).all()

                candidates: list[DuplicateCandidateItem] = []
                for row in rows:
                    grievance: Grievance = row[0]
                    dist = row[1]
                    raw_cos = row[2]
                    sim = _text_similarity(query_tokens, grievance.description)
                    vec_sim = round(max(0.0, float(raw_cos)), 2) if raw_cos is not None else None
                    effective_sim = max(sim, vec_sim) if vec_sim is not None else sim
                    if effective_sim < 0.20:
                        continue
                    candidates.append(
                        DuplicateCandidateItem(
                            id=grievance.id,
                            tracking_id=grievance.tracking_id,
                            category=grievance.category,
                            status=grievance.status,
                            description=grievance.description,
                            distance_meters=round(float(dist), 1) if dist is not None else None,
                            text_similarity=sim,
                            vector_similarity=vec_sim,
                            created_at=grievance.created_at,
                        )
                    )
                candidates.sort(
                    key=lambda item: (
                        -(
                            max(item.text_similarity, item.vector_similarity)
                            if item.vector_similarity is not None
                            else item.text_similarity
                        ),
                        item.distance_meters or 0.0,
                    )
                )
                return DuplicateCheckResponse(
                    match_mode="spatial_and_text",
                    radius_meters=payload.radius_meters,
                    window_days=payload.window_days,
                    candidates=candidates[:10],
                )

            text_stmt = select(Grievance, cos_expr)
            if query_vector is not None:
                text_stmt = text_stmt.outerjoin(
                    GrievanceEmbedding, GrievanceEmbedding.grievance_id == Grievance.id
                )
            text_stmt = text_stmt.where(
                Grievance.tenant_id == tenant_id,
                Grievance.status != "VERIFIED_CLOSED",
                Grievance.created_at >= cutoff,
            )
            if category_filter is not None:
                text_stmt = text_stmt.where(Grievance.category == category_filter)
            text_stmt = text_stmt.order_by(Grievance.created_at.desc()).limit(50)
            text_rows = (await session.execute(text_stmt)).all()
            text_candidates: list[DuplicateCandidateItem] = []
            for row in text_rows:
                grievance = row[0]
                raw_cos = row[1]
                sim = _text_similarity(query_tokens, grievance.description)
                vec_sim = round(max(0.0, float(raw_cos)), 2) if raw_cos is not None else None
                effective_sim = max(sim, vec_sim) if vec_sim is not None else sim
                if effective_sim < 0.25:
                    continue
                text_candidates.append(
                    DuplicateCandidateItem(
                        id=grievance.id,
                        tracking_id=grievance.tracking_id,
                        category=grievance.category,
                        status=grievance.status,
                        description=grievance.description,
                        distance_meters=None,
                        text_similarity=sim,
                        vector_similarity=vec_sim,
                        created_at=grievance.created_at,
                    )
                )
            text_candidates.sort(
                key=lambda item: (
                    -(
                        max(item.text_similarity, item.vector_similarity)
                        if item.vector_similarity is not None
                        else item.text_similarity
                    ),
                    -item.created_at.timestamp(),
                )
            )
            return DuplicateCheckResponse(
                match_mode="text_only",
                radius_meters=payload.radius_meters,
                window_days=payload.window_days,
                candidates=text_candidates[:10],
            )

    async def list_grievances(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        role: Role,
        status_filter: str | None = None,
        category: str | None = None,
    ) -> list[GrievanceSummaryResponse]:
        """List grievances scoped strictly to tenant and caller RBAC visibility."""
        async with self._session_factory() as session:
            geom = cast(Grievance.location, Geometry)
            stmt = select(Grievance, func.ST_Y(geom), func.ST_X(geom)).where(
                Grievance.tenant_id == tenant_id
            )
            if role == Role.SAHAYAK:
                stmt = stmt.where(
                    or_(Grievance.reporter_id == user_id, Grievance.operator_id == user_id)
                )
            elif role not in OFFICIAL_ROLES:
                stmt = stmt.where(Grievance.reporter_id == user_id)

            if status_filter is not None:
                stmt = stmt.where(Grievance.status == status_filter.strip().upper())
            if category is not None:
                stmt = stmt.where(Grievance.category == category.strip().lower())

            stmt = stmt.order_by(Grievance.created_at.desc())
            rows = (await session.execute(stmt)).all()
            return [
                _to_summary(
                    row[0],
                    float(row[1]) if row[1] is not None else None,
                    float(row[2]) if row[2] is not None else None,
                )
                for row in rows
            ]

    async def get_grievance(
        self,
        *,
        tenant_id: UUID,
        grievance_id: UUID,
        user_id: UUID,
        role: Role,
    ) -> GrievanceSummaryResponse:
        """Fetch one grievance enforcing tenant isolation and ownership/official RBAC."""
        async with self._session_factory() as session:
            grievance, lat, lon = await self._load_with_coords(
                session, tenant_id=tenant_id, grievance_id=grievance_id
            )
            self._assert_read_access(grievance, user_id=user_id, role=role)
            return _to_summary(grievance, lat, lon)

    async def list_events(
        self,
        *,
        tenant_id: UUID,
        grievance_id: UUID,
        user_id: UUID,
        role: Role,
    ) -> GrievanceEventListResponse:
        """Return ordered timeline events for a grievance accessible to caller."""
        async with self._session_factory() as session:
            grievance, _, _ = await self._load_with_coords(
                session, tenant_id=tenant_id, grievance_id=grievance_id
            )
            self._assert_read_access(grievance, user_id=user_id, role=role)
            events = (
                (
                    await session.execute(
                        select(GrievanceEvent)
                        .where(
                            GrievanceEvent.tenant_id == tenant_id,
                            GrievanceEvent.grievance_id == grievance_id,
                        )
                        .order_by(GrievanceEvent.created_at.asc())
                    )
                )
                .scalars()
                .all()
            )
            return GrievanceEventListResponse(
                grievance_id=grievance.id,
                tracking_id=grievance.tracking_id,
                events=[
                    GrievanceEventResponse(
                        id=e.id,
                        grievance_id=e.grievance_id,
                        from_status=e.from_status,
                        to_status=e.to_status,
                        actor_id=e.actor_id,
                        note=e.note,
                        created_at=e.created_at,
                    )
                    for e in events
                ],
            )

    async def track_public_by_tracking_id(
        self, *, tracking_id: str
    ) -> PublicGrievanceTrackingResponse:
        """Return PII-free status timeline by public human-readable tracking_id."""
        normalized = tracking_id.strip().upper()
        async with self._session_factory() as session:
            grievance = (
                await session.execute(select(Grievance).where(Grievance.tracking_id == normalized))
            ).scalar_one_or_none()
            if grievance is None:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Tracking ID Not Found",
                    detail="No grievance matches the supplied tracking ID.",
                    error_type="https://gramsetu.local/problems/tracking-not-found",
                )
            events = (
                (
                    await session.execute(
                        select(GrievanceEvent)
                        .where(
                            GrievanceEvent.tenant_id == grievance.tenant_id,
                            GrievanceEvent.grievance_id == grievance.id,
                        )
                        .order_by(GrievanceEvent.created_at.asc())
                    )
                )
                .scalars()
                .all()
            )
            return PublicGrievanceTrackingResponse(
                id=grievance.id,
                tracking_id=grievance.tracking_id,
                tenant_id=grievance.tenant_id,
                category=grievance.category,
                status=grievance.status,
                priority=grievance.priority,
                created_at=grievance.created_at,
                updated_at=grievance.updated_at,
                events=[
                    PublicTrackingEventResponse(
                        from_status=e.from_status,
                        to_status=e.to_status,
                        created_at=e.created_at,
                    )
                    for e in events
                ],
            )

    async def reopen_idempotent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        role: Role,
        grievance_id: UUID,
        idempotency_key: UUID,
        payload: GrievanceReopenRequest,
    ) -> tuple[GrievanceSummaryResponse, bool]:
        """Idempotently reopen a RESOLVED/VERIFIED_CLOSED grievance back to active queue."""
        async with self._session_factory() as session:
            existing = await self._find_receipt(
                session, tenant_id=tenant_id, client_uuid=idempotency_key
            )
            if existing is not None:
                return GrievanceSummaryResponse.model_validate(existing.response_json), True

            grievance, lat, lon = await self._load_with_coords(
                session, tenant_id=tenant_id, grievance_id=grievance_id
            )
            self._assert_owner_or_sahayak(grievance, user_id=actor_id, role=role)
            if grievance.status not in {"RESOLVED", "VERIFIED_CLOSED"}:
                raise ProblemDetailError(
                    status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                    title="Invalid Status Transition",
                    detail="Only RESOLVED or VERIFIED_CLOSED grievances can be reopened.",
                    error_type="https://gramsetu.local/problems/invalid-status-transition",
                )

            now = datetime.now(UTC)
            prev = grievance.status
            grievance.status = "REOPENED"
            grievance.updated_at = now
            summary = _to_summary(grievance, lat, lon)
            session.add_all(
                [
                    GrievanceEvent(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        grievance_id=grievance.id,
                        from_status=prev,
                        to_status="REOPENED",
                        actor_id=actor_id,
                        note=payload.reason.strip(),
                        created_at=now,
                    ),
                    SyncReceipt(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        client_uuid=idempotency_key,
                        entity_type="grievance_reopen",
                        server_id=grievance.id,
                        response_json=summary.model_dump(mode="json"),
                        created_at=now,
                    ),
                ]
            )
            try:
                await session.commit()
                return summary, False
            except IntegrityError:
                await session.rollback()
                replay = await self._find_receipt(
                    session, tenant_id=tenant_id, client_uuid=idempotency_key
                )
                if replay is not None:
                    return GrievanceSummaryResponse.model_validate(replay.response_json), True
                raise

    async def feedback_idempotent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        role: Role,
        grievance_id: UUID,
        idempotency_key: UUID,
        payload: GrievanceFeedbackRequest,
    ) -> tuple[GrievanceEventResponse, bool]:
        """Idempotently record citizen feedback without altering ticket status."""
        async with self._session_factory() as session:
            existing = await self._find_receipt(
                session, tenant_id=tenant_id, client_uuid=idempotency_key
            )
            if existing is not None:
                return GrievanceEventResponse.model_validate(existing.response_json), True

            grievance, _, _ = await self._load_with_coords(
                session, tenant_id=tenant_id, grievance_id=grievance_id
            )
            self._assert_owner_or_sahayak(grievance, user_id=actor_id, role=role)

            now = datetime.now(UTC)
            comment = f" — {payload.comment.strip()}" if payload.comment else ""
            event = GrievanceEvent(
                id=uuid4(),
                tenant_id=tenant_id,
                grievance_id=grievance.id,
                from_status=grievance.status,
                to_status=grievance.status,
                actor_id=actor_id,
                note=f"Citizen feedback ({payload.rating}/5){comment}",
                created_at=now,
            )
            response_model = GrievanceEventResponse(
                id=event.id,
                grievance_id=event.grievance_id,
                from_status=event.from_status,
                to_status=event.to_status,
                actor_id=event.actor_id,
                note=event.note,
                created_at=now,
            )
            session.add_all(
                [
                    event,
                    SyncReceipt(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        client_uuid=idempotency_key,
                        entity_type="grievance_feedback",
                        server_id=event.id,
                        response_json=response_model.model_dump(mode="json"),
                        created_at=now,
                    ),
                ]
            )
            try:
                await session.commit()
                return response_model, False
            except IntegrityError:
                await session.rollback()
                replay = await self._find_receipt(
                    session, tenant_id=tenant_id, client_uuid=idempotency_key
                )
                if replay is not None:
                    return GrievanceEventResponse.model_validate(replay.response_json), True
                raise

    async def assign_with_audit(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        grievance_id: UUID,
        payload: GrievanceAssignRequest,
    ) -> GrievanceSummaryResponse:
        """Assign grievance department/assignee/priority and record event + audit_log."""
        async with self._session_factory() as session:
            grievance, lat, lon = await self._load_with_coords(
                session, tenant_id=tenant_id, grievance_id=grievance_id
            )
            before = _snapshot(grievance)

            if payload.department_id is not None:
                dept_tenant = (
                    await session.execute(
                        select(Department.tenant_id).where(Department.id == payload.department_id)
                    )
                ).scalar_one_or_none()
                if dept_tenant != tenant_id:
                    raise ProblemDetailError(
                        status_code=status.HTTP_404_NOT_FOUND,
                        title="Department Not Found",
                        detail="Referenced department_id does not exist in this Gram Panchayat.",
                        error_type="https://gramsetu.local/problems/department-not-found",
                    )
                grievance.department_id = payload.department_id

            if payload.assignee_id is not None:
                user_tenant = (
                    await session.execute(
                        select(User.tenant_id).where(User.id == payload.assignee_id)
                    )
                ).scalar_one_or_none()
                if user_tenant != tenant_id:
                    raise ProblemDetailError(
                        status_code=status.HTTP_404_NOT_FOUND,
                        title="Assignee Not Found",
                        detail="Referenced assignee_id does not exist in this Gram Panchayat.",
                        error_type="https://gramsetu.local/problems/assignee-not-found",
                    )

            if payload.priority is not None:
                grievance.priority = payload.priority

            now = datetime.now(UTC)
            prev_status = grievance.status
            if prev_status in {"SUBMITTED", "REOPENED"}:
                grievance.status = "ASSIGNED"
            grievance.updated_at = now
            after = _snapshot(grievance)

            note_parts = [payload.note.strip()] if payload.note else []
            if payload.assignee_id is not None:
                note_parts.append(f"Assigned responder {payload.assignee_id}")
            session.add_all(
                [
                    GrievanceEvent(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        grievance_id=grievance.id,
                        from_status=prev_status,
                        to_status=grievance.status,
                        actor_id=actor_id,
                        note="; ".join(note_parts) if note_parts else "Assigned by official",
                        created_at=now,
                    ),
                    AuditLog(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        actor_id=actor_id,
                        action="grievance.assign",
                        entity_type="grievance",
                        entity_id=grievance.id,
                        before_json=before,
                        after_json=after,
                        created_at=now,
                    ),
                ]
            )
            await session.commit()
            return _to_summary(grievance, lat, lon)

    async def verify_resolution_idempotent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        role: Role,
        grievance_id: UUID,
        idempotency_key: UUID,
        payload: GrievanceVerifyRequest,
    ) -> tuple[GrievanceSummaryResponse, bool]:
        """Verify RESOLVED grievance resolution and transition to VERIFIED_CLOSED."""
        async with self._session_factory() as session:
            existing = await self._find_receipt(
                session, tenant_id=tenant_id, client_uuid=idempotency_key
            )
            if existing is not None:
                return GrievanceSummaryResponse.model_validate(existing.response_json), True

            grievance, lat, lon = await self._load_with_coords(
                session, tenant_id=tenant_id, grievance_id=grievance_id
            )
            self._assert_owner_or_sahayak(grievance, user_id=actor_id, role=role)
            if grievance.status != "RESOLVED":
                raise ProblemDetailError(
                    status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                    title="Invalid Status Transition",
                    detail="Only RESOLVED grievances can be verified by the citizen.",
                    error_type="https://gramsetu.local/problems/invalid-status-transition",
                )

            before = _snapshot(grievance)
            now = datetime.now(UTC)
            grievance.status = "VERIFIED_CLOSED"
            grievance.updated_at = now
            note_parts = []
            if payload.rating is not None:
                note_parts.append(f"Verified resolved (rating {payload.rating}/5)")
            else:
                note_parts.append("Verified resolved")
            if payload.note and payload.note.strip():
                note_parts.append(payload.note.strip())
            summary = _to_summary(grievance, lat, lon)
            session.add_all(
                [
                    GrievanceEvent(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        grievance_id=grievance.id,
                        from_status="RESOLVED",
                        to_status="VERIFIED_CLOSED",
                        actor_id=actor_id,
                        note="; ".join(note_parts),
                        created_at=now,
                    ),
                    AuditLog(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        actor_id=actor_id,
                        action="grievance.verify",
                        entity_type="grievance",
                        entity_id=grievance.id,
                        before_json=before,
                        after_json=_snapshot(grievance),
                        created_at=now,
                    ),
                    SyncReceipt(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        client_uuid=idempotency_key,
                        entity_type="grievance_verify",
                        server_id=grievance.id,
                        response_json=summary.model_dump(mode="json"),
                        created_at=now,
                    ),
                ]
            )
            try:
                await session.commit()
                return summary, False
            except IntegrityError:
                await session.rollback()
                replay = await self._find_receipt(
                    session, tenant_id=tenant_id, client_uuid=idempotency_key
                )
                if replay is not None:
                    return GrievanceSummaryResponse.model_validate(replay.response_json), True
                raise

    async def update_status_with_audit(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        grievance_id: UUID,
        payload: GrievanceStatusUpdateRequest,
    ) -> GrievanceSummaryResponse:
        """Transition grievance status following the workflow matrix + audit_log."""
        async with self._session_factory() as session:
            grievance, lat, lon = await self._load_with_coords(
                session, tenant_id=tenant_id, grievance_id=grievance_id
            )
            before = _snapshot(grievance)
            prev_status = grievance.status
            allowed = ALLOWED_STATUS_TRANSITIONS.get(prev_status, frozenset())
            if payload.to_status not in allowed:
                raise ProblemDetailError(
                    status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                    title="Invalid Status Transition",
                    detail=(
                        f"Transition {prev_status} -> {payload.to_status} is not permitted."
                    ),
                    error_type="https://gramsetu.local/problems/invalid-status-transition",
                )
            now = datetime.now(UTC)
            grievance.status = payload.to_status
            grievance.updated_at = now

            session.add_all(
                [
                    GrievanceEvent(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        grievance_id=grievance.id,
                        from_status=prev_status,
                        to_status=payload.to_status,
                        actor_id=actor_id,
                        note=payload.note.strip() if payload.note else None,
                        created_at=now,
                    ),
                    AuditLog(
                        id=uuid4(),
                        tenant_id=tenant_id,
                        actor_id=actor_id,
                        action="grievance.status",
                        entity_type="grievance",
                        entity_id=grievance.id,
                        before_json=before,
                        after_json=_snapshot(grievance),
                        created_at=now,
                    ),
                ]
            )
            await session.commit()
            return _to_summary(grievance, lat, lon)

    async def _load_with_coords(
        self,
        session: AsyncSession,
        *,
        tenant_id: UUID,
        grievance_id: UUID,
    ) -> tuple[Grievance, float | None, float | None]:
        geom = cast(Grievance.location, Geometry)
        row = (
            await session.execute(
                select(Grievance, func.ST_Y(geom), func.ST_X(geom)).where(
                    Grievance.id == grievance_id,
                    Grievance.tenant_id == tenant_id,
                )
            )
        ).one_or_none()
        if row is None:
            raise ProblemDetailError(
                status_code=status.HTTP_404_NOT_FOUND,
                title="Grievance Not Found",
                detail="Grievance not found in this Gram Panchayat.",
                error_type="https://gramsetu.local/problems/grievance-not-found",
            )
        return (
            row[0],
            float(row[1]) if row[1] is not None else None,
            float(row[2]) if row[2] is not None else None,
        )

    def _assert_read_access(self, grievance: Grievance, *, user_id: UUID, role: Role) -> None:
        if role in OFFICIAL_ROLES:
            return
        if role == Role.SAHAYAK and (
            grievance.reporter_id == user_id or grievance.operator_id == user_id
        ):
            return
        if grievance.reporter_id == user_id:
            return
        raise ProblemDetailError(
            status_code=status.HTTP_403_FORBIDDEN,
            title="Forbidden",
            detail="You do not have permission to view this grievance.",
            error_type="https://gramsetu.local/problems/forbidden-grievance",
        )

    def _assert_owner_or_sahayak(
        self, grievance: Grievance, *, user_id: UUID, role: Role
    ) -> None:
        is_owner = grievance.reporter_id == user_id
        is_assisting_sahayak = role == Role.SAHAYAK and grievance.operator_id == user_id
        if not (is_owner or is_assisting_sahayak):
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Only the reporting citizen or assisting Sahayak can perform this action.",
                error_type="https://gramsetu.local/problems/forbidden-grievance",
            )

    async def _find_receipt(
        self,
        session: AsyncSession,
        *,
        tenant_id: UUID,
        client_uuid: UUID,
    ) -> SyncReceipt | None:
        return (
            await session.execute(
                select(SyncReceipt).where(
                    SyncReceipt.tenant_id == tenant_id,
                    SyncReceipt.client_uuid == client_uuid,
                )
            )
        ).scalar_one_or_none()
