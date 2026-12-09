"""Service layer for field worker inspection tasks and idempotent reports."""

from uuid import UUID

from fastapi import status

from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.repositories.inspection_repo import SqlAlchemyInspectionRepository
from app.schemas.inspection import (
    InspectionReportCreateRequest,
    InspectionReportResponse,
    InspectionTaskCreateRequest,
    InspectionTaskListResponse,
    InspectionTaskResponse,
)


class InspectionService:
    """Coordinates tenant-scoped inspection tasks and offline report idempotency."""

    def __init__(self, inspection_repo: SqlAlchemyInspectionRepository) -> None:
        self._inspection_repo = inspection_repo

    async def list_tasks(
        self,
        *,
        auth: AuthContext,
        status_filter: str | None = None,
    ) -> InspectionTaskListResponse:
        """List inspection tasks assigned to caller (field_worker) or entire GP (official/admin)."""
        return await self._inspection_repo.list_tasks(
            tenant_id=auth.tenant_id,
            actor_id=auth.user_id,
            role=auth.role,
            status_filter=status_filter,
        )

    async def create_task(
        self,
        *,
        auth: AuthContext,
        payload: InspectionTaskCreateRequest,
    ) -> InspectionTaskResponse:
        """Create and assign an inspection task within caller's Gram Panchayat."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Staff account required",
                detail="Authenticated official or admin user ID is required.",
                error_type="forbidden",
            )
        return await self._inspection_repo.create_task(
            tenant_id=auth.tenant_id,
            actor_id=auth.user_id,
            payload=payload,
        )

    async def submit_report(
        self,
        *,
        auth: AuthContext,
        idempotency_key: UUID,
        payload: InspectionReportCreateRequest,
    ) -> tuple[InspectionReportResponse, bool]:
        """Persist an offline inspection report with Idempotency-Key enforcement."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Staff account required",
                detail="Authenticated field worker user ID is required.",
                error_type="forbidden",
            )
        if idempotency_key != payload.client_uuid:
            raise ProblemDetailError(
                status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                title="Idempotency-Key mismatch",
                detail="Idempotency-Key header must match payload client_uuid.",
                error_type="idempotency_key_mismatch",
            )
        return await self._inspection_repo.submit_report_idempotent(
            tenant_id=auth.tenant_id,
            author_id=auth.user_id,
            role=auth.role,
            payload=payload,
        )
