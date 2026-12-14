"""PostgreSQL + PostGIS repository for field inspection tasks and idempotent reports."""

from datetime import UTC, datetime
from typing import Any
from uuid import UUID

from fastapi import status
from geoalchemy2 import Geometry
from sqlalchemy import cast, func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.core.errors import ProblemDetailError
from app.models.core import (
    AuditLog,
    InspectionReport,
    InspectionTask,
    MediaAsset,
    SyncReceipt,
    User,
)
from app.schemas.inspection import (
    InspectionReportCreateRequest,
    InspectionReportResponse,
    InspectionTaskCreateRequest,
    InspectionTaskListResponse,
    InspectionTaskResponse,
)

TASK_ASSIGNEE_ROLES: frozenset[str] = frozenset(
    {Role.FIELD_WORKER.value, Role.OFFICIAL.value, Role.ADMIN.value}
)


def _point_wkt(latitude: float | None, longitude: float | None) -> str | None:
    if latitude is None or longitude is None:
        return None
    return f"SRID=4326;POINT({longitude} {latitude})"


def _to_task_response(
    row: InspectionTask,
    latitude: float | None = None,
    longitude: float | None = None,
) -> InspectionTaskResponse:
    return InspectionTaskResponse(
        id=row.id,
        tenant_id=row.tenant_id,
        assignee_id=row.assignee_id,
        title=row.title,
        checklist_json=row.checklist_json,
        latitude=latitude,
        longitude=longitude,
        status=row.status,
        due_at=row.due_at,
        updated_at=row.updated_at,
    )


class SqlAlchemyInspectionRepository:
    """Async repository managing tenant-scoped field tasks and idempotent reports."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    async def list_tasks(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID | None,
        role: Role,
        status_filter: str | None = None,
    ) -> InspectionTaskListResponse:
        """List inspection tasks scoped strictly to tenant and, for field workers, assignee."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            geom = cast(InspectionTask.location, Geometry(geometry_type="POINT", srid=4326))
            stmt = select(
                InspectionTask,
                func.ST_Y(geom),
                func.ST_X(geom),
            ).where(InspectionTask.tenant_id == tenant_id)
            if role == Role.FIELD_WORKER and actor_id is not None:
                stmt = stmt.where(InspectionTask.assignee_id == actor_id)
            if status_filter:
                stmt = stmt.where(InspectionTask.status == status_filter.strip().lower())
            stmt = stmt.order_by(
                InspectionTask.due_at.asc().nullslast(),
                InspectionTask.updated_at.desc(),
            )
            rows = (await session.execute(stmt)).all()
            return InspectionTaskListResponse(
                items=[
                    _to_task_response(
                        row[0],
                        latitude=float(row[1]) if row[1] is not None else None,
                        longitude=float(row[2]) if row[2] is not None else None,
                    )
                    for row in rows
                ],
                server_time=now,
            )

    async def create_task(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        payload: InspectionTaskCreateRequest,
    ) -> InspectionTaskResponse:
        """Assign an inspection task to a field worker or official within the same tenant."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            assignee = await session.scalar(
                select(User).where(
                    User.id == payload.assignee_id,
                    User.tenant_id == tenant_id,
                )
            )
            if assignee is None:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Assignee not found",
                    detail="Target assignee user does not belong to this Gram Panchayat.",
                    error_type="assignee_not_found",
                )
            if assignee.role not in TASK_ASSIGNEE_ROLES:
                raise ProblemDetailError(
                    status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                    title="Invalid assignee role",
                    detail=(
                        "Inspection tasks can only be assigned to "
                        "field workers, officials, or admins."
                    ),
                    error_type="invalid_assignee_role",
                )
            checklist_items = [item.strip() for item in payload.checklist_items if item.strip()]
            if not checklist_items:
                raise ProblemDetailError(
                    status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                    title="Empty checklist",
                    detail="Provide at least one non-empty checklist item.",
                    error_type="invalid_checklist",
                )
            task = InspectionTask(
                tenant_id=tenant_id,
                assignee_id=assignee.id,
                title=payload.title.strip(),
                location=_point_wkt(payload.latitude, payload.longitude),
                checklist_json={"items": checklist_items},
                status="assigned",
                due_at=payload.due_at,
                updated_at=now,
            )
            session.add(task)
            await session.flush()
            session.add(
                AuditLog(
                    tenant_id=tenant_id,
                    actor_id=actor_id,
                    action="inspection_task_created",
                    entity_type="inspection_task",
                    entity_id=task.id,
                    before_json=None,
                    after_json={
                        "id": str(task.id),
                        "assignee_id": str(task.assignee_id),
                        "title": task.title,
                        "status": task.status,
                    },
                )
            )
            await session.commit()
            await session.refresh(task)
            return _to_task_response(
                task,
                latitude=payload.latitude,
                longitude=payload.longitude,
            )

    async def submit_report_idempotent(
        self,
        *,
        tenant_id: UUID,
        author_id: UUID,
        role: Role,
        payload: InspectionReportCreateRequest,
    ) -> tuple[InspectionReportResponse, bool]:
        """Store an offline inspection report idempotently and update task status."""
        async with self._session_factory() as session:
            existing = await self._load_receipt(
                session,
                tenant_id=tenant_id,
                client_uuid=payload.client_uuid,
            )
            if existing is not None:
                return existing, True

            task = await session.scalar(
                select(InspectionTask).where(
                    InspectionTask.id == payload.task_id,
                    InspectionTask.tenant_id == tenant_id,
                )
            )
            if task is None:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Inspection task not found",
                    detail="Inspection task was not found in this Gram Panchayat.",
                    error_type="inspection_task_not_found",
                )
            if role == Role.FIELD_WORKER and task.assignee_id != author_id:
                raise ProblemDetailError(
                    status_code=status.HTTP_403_FORBIDDEN,
                    title="Forbidden",
                    detail="Field workers can only submit reports for their assigned tasks.",
                    error_type="forbidden",
                )

            now = datetime.now(UTC)
            if payload.evidence_asset_ids:
                unique_ids = list(dict.fromkeys(payload.evidence_asset_ids))
                media_rows = (
                    await session.execute(
                        select(MediaAsset.id, MediaAsset.owner_id).where(
                            MediaAsset.tenant_id == tenant_id,
                            MediaAsset.id.in_(unique_ids),
                        )
                    )
                ).all()
                if len(media_rows) != len(unique_ids):
                    raise ProblemDetailError(
                        status_code=status.HTTP_404_NOT_FOUND,
                        title="Media Asset Not Found",
                        detail=(
                            "One or more evidence_asset_ids do not exist in this Gram Panchayat."
                        ),
                        error_type="https://gramsetu.local/problems/media-not-found",
                    )
                if any(row[1] != author_id for row in media_rows):
                    raise ProblemDetailError(
                        status_code=status.HTTP_403_FORBIDDEN,
                        title="Forbidden",
                        detail="Evidence attachments must belong to the submitting user.",
                        error_type="https://gramsetu.local/problems/media-ownership-denied",
                    )
            evidence_ids = [str(asset_id) for asset_id in payload.evidence_asset_ids]
            next_task_status = "completed" if payload.mark_completed else "in_progress"
            before_task_status = task.status

            report = InspectionReport(
                client_uuid=payload.client_uuid,
                tenant_id=tenant_id,
                task_id=task.id,
                author_id=author_id,
                notes=payload.notes.strip(),
                evidence_asset_ids=evidence_ids,
                location=_point_wkt(payload.latitude, payload.longitude),
                created_at=now,
            )
            task.status = next_task_status
            task.updated_at = now
            if payload.checklist_completed:
                merged_checklist: dict[str, Any] = dict(task.checklist_json)
                merged_checklist["completed"] = list(payload.checklist_completed)
                task.checklist_json = merged_checklist

            session.add(report)
            await session.flush()

            response = InspectionReportResponse(
                id=report.id,
                client_uuid=report.client_uuid,
                tenant_id=report.tenant_id,
                task_id=report.task_id,
                author_id=report.author_id,
                notes=report.notes,
                evidence_asset_ids=evidence_ids,
                latitude=payload.latitude,
                longitude=payload.longitude,
                task_status=next_task_status,
                created_at=report.created_at,
            )
            session.add(
                SyncReceipt(
                    tenant_id=tenant_id,
                    client_uuid=payload.client_uuid,
                    entity_type="inspection_report",
                    server_id=report.id,
                    response_json=response.model_dump(mode="json"),
                )
            )
            session.add(
                AuditLog(
                    tenant_id=tenant_id,
                    actor_id=author_id,
                    action="inspection_report_submitted",
                    entity_type="inspection_task",
                    entity_id=task.id,
                    before_json={"status": before_task_status},
                    after_json={
                        "status": next_task_status,
                        "report_id": str(report.id),
                        "evidence_count": len(evidence_ids),
                    },
                )
            )
            try:
                await session.commit()
            except IntegrityError:
                await session.rollback()
                raced = await self._load_receipt(
                    session,
                    tenant_id=tenant_id,
                    client_uuid=payload.client_uuid,
                )
                if raced is not None:
                    return raced, True
                raise
            return response, False

    async def _load_receipt(
        self,
        session: AsyncSession,
        *,
        tenant_id: UUID,
        client_uuid: UUID,
    ) -> InspectionReportResponse | None:
        receipt = await session.scalar(
            select(SyncReceipt).where(
                SyncReceipt.tenant_id == tenant_id,
                SyncReceipt.client_uuid == client_uuid,
                SyncReceipt.entity_type == "inspection_report",
            )
        )
        if receipt is None:
            return None
        return InspectionReportResponse.model_validate(receipt.response_json)
