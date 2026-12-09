"""Business logic for grievance lifecycle, tracking, reopen, feedback, and official ops."""

from datetime import UTC, datetime
from uuid import UUID

from fastapi import status

from app.auth.roles import GRIEVANCE_FILER_ROLES, OFFICIAL_ROLES
from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.repositories.grievance_repo import SqlAlchemyGrievanceRepository
from app.schemas.grievance import (
    DuplicateCheckRequest,
    DuplicateCheckResponse,
    GrievanceAssignRequest,
    GrievanceClassifyResponse,
    GrievanceEventListResponse,
    GrievanceEventResponse,
    GrievanceFeedbackRequest,
    GrievanceListResponse,
    GrievanceReopenRequest,
    GrievanceStatusUpdateRequest,
    GrievanceSummaryResponse,
    GrievanceVerifyRequest,
    PublicGrievanceTrackingResponse,
)
from app.services.classifier_service import classify_grievance_text

GRIEVANCE_READ_ROLES = (*GRIEVANCE_FILER_ROLES, *OFFICIAL_ROLES)


class GrievanceService:
    """Service coordinating RBAC-enforced grievance queries and audit-logged updates."""

    def __init__(self, grievance_repo: SqlAlchemyGrievanceRepository) -> None:
        self._repo = grievance_repo

    async def list_grievances(
        self,
        *,
        auth: AuthContext,
        status_filter: str | None = None,
        category: str | None = None,
    ) -> GrievanceListResponse:
        """List grievances scoped to caller's tenant and RBAC role."""
        actor_id = self._require_reader(auth)
        items = await self._repo.list_grievances(
            tenant_id=auth.tenant_id,
            user_id=actor_id,
            role=auth.role,
            status_filter=status_filter,
            category=category,
        )
        return GrievanceListResponse(items=items, server_time=datetime.now(UTC))

    async def get_grievance(
        self, *, auth: AuthContext, grievance_id: UUID
    ) -> GrievanceSummaryResponse:
        """Get one grievance detail enforcing RBAC and tenant isolation."""
        actor_id = self._require_reader(auth)
        return await self._repo.get_grievance(
            tenant_id=auth.tenant_id,
            grievance_id=grievance_id,
            user_id=actor_id,
            role=auth.role,
        )

    async def list_events(
        self, *, auth: AuthContext, grievance_id: UUID
    ) -> GrievanceEventListResponse:
        """Return status/feedback timeline events for a grievance."""
        actor_id = self._require_reader(auth)
        return await self._repo.list_events(
            tenant_id=auth.tenant_id,
            grievance_id=grievance_id,
            user_id=actor_id,
            role=auth.role,
        )

    async def track_public(self, *, tracking_id: str) -> PublicGrievanceTrackingResponse:
        """Return PII-free public status timeline by human-readable tracking_id."""
        return await self._repo.track_public_by_tracking_id(tracking_id=tracking_id)

    async def classify_preview(
        self, *, auth: AuthContext, description: str
    ) -> GrievanceClassifyResponse:
        """Predict grievance category deterministically and resolve target department."""
        self._require_reader(auth)
        prediction = classify_grievance_text(description)
        department_id = await self._repo.find_department_id_by_name(
            tenant_id=auth.tenant_id,
            department_name=prediction.department_name,
        )
        return GrievanceClassifyResponse(
            category=prediction.category,
            confidence=prediction.confidence,
            department_id=department_id,
            department_name=prediction.department_name,
            matched_rules=prediction.matched_rules,
            classifier_version=prediction.classifier_version,
        )

    async def check_duplicates(
        self, *, auth: AuthContext, payload: DuplicateCheckRequest
    ) -> DuplicateCheckResponse:
        """Find nearby/similar open grievances scoped strictly to caller's tenant."""
        self._require_reader(auth)
        return await self._repo.find_duplicate_candidates(
            tenant_id=auth.tenant_id, payload=payload
        )

    async def reopen(
        self,
        *,
        auth: AuthContext,
        grievance_id: UUID,
        idempotency_key: UUID,
        payload: GrievanceReopenRequest,
    ) -> tuple[GrievanceSummaryResponse, bool]:
        """Reopen a resolved/closed grievance idempotently."""
        actor_id = self._require_filer(auth)
        return await self._repo.reopen_idempotent(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            role=auth.role,
            grievance_id=grievance_id,
            idempotency_key=idempotency_key,
            payload=payload,
        )

    async def submit_feedback(
        self,
        *,
        auth: AuthContext,
        grievance_id: UUID,
        idempotency_key: UUID,
        payload: GrievanceFeedbackRequest,
    ) -> tuple[GrievanceEventResponse, bool]:
        """Submit idempotent feedback on a grievance without altering status."""
        actor_id = self._require_filer(auth)
        return await self._repo.feedback_idempotent(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            role=auth.role,
            grievance_id=grievance_id,
            idempotency_key=idempotency_key,
            payload=payload,
        )

    async def verify_resolution(
        self,
        *,
        auth: AuthContext,
        grievance_id: UUID,
        idempotency_key: UUID,
        payload: GrievanceVerifyRequest,
    ) -> tuple[GrievanceSummaryResponse, bool]:
        """Citizen/Sahayak confirmation closing a RESOLVED ticket as VERIFIED_CLOSED."""
        actor_id = self._require_filer(auth)
        return await self._repo.verify_resolution_idempotent(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            role=auth.role,
            grievance_id=grievance_id,
            idempotency_key=idempotency_key,
            payload=payload,
        )

    async def assign_grievance(
        self,
        *,
        auth: AuthContext,
        grievance_id: UUID,
        payload: GrievanceAssignRequest,
    ) -> GrievanceSummaryResponse:
        """Assign a grievance as an official/admin."""
        actor_id = self._require_official(auth)
        return await self._repo.assign_with_audit(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            grievance_id=grievance_id,
            payload=payload,
        )

    async def update_status(
        self,
        *,
        auth: AuthContext,
        grievance_id: UUID,
        payload: GrievanceStatusUpdateRequest,
    ) -> GrievanceSummaryResponse:
        """Update grievance status as an official/admin."""
        actor_id = self._require_official(auth)
        return await self._repo.update_status_with_audit(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            grievance_id=grievance_id,
            payload=payload,
        )

    def _require_reader(self, auth: AuthContext) -> UUID:
        if auth.user_id is None or auth.role not in GRIEVANCE_READ_ROLES:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Insufficient role to read grievance records.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        return auth.user_id

    def _require_filer(self, auth: AuthContext) -> UUID:
        if auth.user_id is None or auth.role not in GRIEVANCE_FILER_ROLES:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Only citizen or Sahayak accounts can submit grievance actions.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        return auth.user_id

    def _require_official(self, auth: AuthContext) -> UUID:
        if auth.user_id is None or auth.role not in OFFICIAL_ROLES:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Only Panchayat officials and admins can manage grievance routing.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        return auth.user_id
