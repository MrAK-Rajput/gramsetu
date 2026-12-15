"""Business logic for grievance lifecycle, tracking, reopen, feedback, and official ops."""

from datetime import UTC, datetime
from uuid import UUID

from fastapi import status

from app.auth.roles import GRIEVANCE_FILER_ROLES, OFFICIAL_ROLES, Role
from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.repositories.grievance_repo import SqlAlchemyGrievanceRepository
from app.schemas.grievance import (
    AdminMetricsResponse,
    AssignableUserListResponse,
    DepartmentCreateRequest,
    DepartmentListResponse,
    DepartmentSummaryItem,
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
    SlaBreachCheckResponse,
)
from app.services.ai_client import AiServiceClient
from app.services.classifier_service import classify_grievance_text, recommended_department_name

GRIEVANCE_READ_ROLES = (*GRIEVANCE_FILER_ROLES, *OFFICIAL_ROLES)


class GrievanceService:
    """Service coordinating RBAC-enforced grievance queries and audit-logged updates."""

    def __init__(
        self,
        grievance_repo: SqlAlchemyGrievanceRepository,
        ai_client: AiServiceClient | None = None,
    ) -> None:
        self._repo = grievance_repo
        self._ai_client = ai_client

    async def list_grievances(
        self,
        *,
        auth: AuthContext,
        status_filter: str | None = None,
        category: str | None = None,
        sort: str = "priority_sla",
        limit: int = 50,
        offset: int = 0,
    ) -> GrievanceListResponse:
        """List grievances scoped to caller's tenant and RBAC role."""
        actor_id = self._require_reader(auth)
        items, total = await self._repo.list_grievances(
            tenant_id=auth.tenant_id,
            user_id=actor_id,
            role=auth.role,
            status_filter=status_filter,
            category=category,
            sort=sort,
            limit=limit,
            offset=offset,
        )
        has_more = (offset + len(items)) < total
        return GrievanceListResponse(
            items=items,
            total=total,
            limit=limit,
            offset=offset,
            has_more=has_more,
            next_offset=(offset + len(items)) if has_more else None,
            server_time=datetime.now(UTC),
        )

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
        """Predict grievance category using ai-service ML model or deterministic fallback."""
        self._require_reader(auth)
        ml_pred = (
            await self._ai_client.classify_grievance(description)
            if self._ai_client is not None
            else None
        )
        if ml_pred is not None:
            dept_name = recommended_department_name(ml_pred.category)
            department_id = await self._repo.find_department_id_by_name(
                tenant_id=auth.tenant_id,
                department_name=dept_name,
            )
            return GrievanceClassifyResponse(
                category=ml_pred.category,
                confidence=ml_pred.confidence,
                department_id=department_id,
                department_name=dept_name,
                matched_rules=[],
                classifier_version=ml_pred.classifier_version,
            )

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
        """Find nearby/similar open grievances using PostGIS + pgvector cosine + token overlap."""
        self._require_reader(auth)
        emb_pair = (
            await self._ai_client.embed_text_with_model(payload.description)
            if self._ai_client is not None
            else None
        )
        query_vector = emb_pair[0] if emb_pair is not None else None
        query_model = emb_pair[1] if emb_pair is not None else None
        return await self._repo.find_duplicate_candidates(
            tenant_id=auth.tenant_id,
            payload=payload,
            query_vector=query_vector,
            query_model=query_model,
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

    async def get_metrics(self, *, auth: AuthContext) -> AdminMetricsResponse:
        """Return tenant-scoped analytics metrics for official, verifier, or admin."""
        if auth.user_id is None or auth.role not in (*OFFICIAL_ROLES, Role.VERIFIER):
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Staff role required to view Gram Panchayat analytics.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        return await self._repo.get_admin_metrics(tenant_id=auth.tenant_id)

    async def retriage_grievance(
        self, *, auth: AuthContext, grievance_id: UUID
    ) -> GrievanceSummaryResponse:
        """Re-run deep AI triage and priority/SLA scoring on an existing grievance."""
        actor_id = self._require_official(auth)
        current = await self._repo.get_grievance(
            tenant_id=auth.tenant_id,
            grievance_id=grievance_id,
            user_id=actor_id,
            role=auth.role,
        )
        triage = (
            await self._ai_client.triage_grievance(
                current.description,
                channel=current.channel,
                deep_triage=True,
            )
            if self._ai_client is not None
            else None
        )
        emb_pair = (
            await self._ai_client.embed_text_with_model(current.description)
            if self._ai_client is not None
            else None
        )
        return await self._repo.apply_retriage_with_audit(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            grievance_id=grievance_id,
            triage_result=triage,
            embedding_vector=emb_pair[0] if emb_pair else None,
            embedding_model=emb_pair[1] if emb_pair else None,
        )

    async def check_sla_breaches(self, *, auth: AuthContext) -> SlaBreachCheckResponse:
        """Scan overdue active grievances and escalate priority one tier with audit events."""
        actor_id = self._require_official(auth)
        return await self._repo.check_sla_breaches(tenant_id=auth.tenant_id, actor_id=actor_id)

    async def list_departments(self, *, auth: AuthContext) -> DepartmentListResponse:
        """List routing departments configured for the caller's Gram Panchayat."""
        if auth.user_id is None or auth.role not in (*OFFICIAL_ROLES, Role.VERIFIER):
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Staff role required to view departments.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        return await self._repo.list_departments(tenant_id=auth.tenant_id)

    async def create_department(
        self, *, auth: AuthContext, payload: DepartmentCreateRequest
    ) -> DepartmentSummaryItem:
        """Create a new Gram Panchayat department target for routing/forwarding."""
        actor_id = self._require_official(auth)
        return await self._repo.create_department(
            tenant_id=auth.tenant_id,
            actor_id=actor_id,
            payload=payload,
        )

    async def list_assignable_users(self, *, auth: AuthContext) -> AssignableUserListResponse:
        """List active field workers & officials in the tenant with open workload counts."""
        self._require_official(auth)
        return await self._repo.list_assignable_users(tenant_id=auth.tenant_id)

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
