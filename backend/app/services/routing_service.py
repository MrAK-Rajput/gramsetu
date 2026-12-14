"""Deterministic routing, SLA prioritization, spatial/vector clustering & workload forwarding."""

import re
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
from typing import Any
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.auth.roles import Role
from app.models.core import Grievance, GrievanceEmbedding, User
from app.services.ai_client import AiTriageResult
from app.services.classifier_service import classify_grievance_text

SLA_HOURS_BY_PRIORITY: dict[str, int] = {
    "urgent": 4,
    "high": 24,
    "normal": 72,
    "low": 168,
}

AUTO_FORWARD_CONFIDENCE_THRESHOLD = 0.80

_LOCAL_URGENT_PATTERN = re.compile(
    r"(?i)(live\s*(electric)?\s*wire|hanging\s*wire|transformer\s*(spark|fire|burn)|"
    r"current\s*lag|taar\s*(toot|latak)|sparking|चिंगारी|जीवित\s*तार|"
    r"contaminated\s*(drinking|tap)?\s*water|diarrhea\s*outbreak|ganda\s*pani\s*peene\s*se|"
    r"bridge\s*collaps|culvert\s*collaps|puliya\s*(toot|gir)|पुलिया\s*टूट)"
)
_LOCAL_HIGH_PATTERN = re.compile(
    r"(?i)(no\s*water\s*for\s*[3-9]\d*\s*days|[3-9]\d*\s*din\s*se|तीन\s*दिन\s*से|"
    r"transformer\s*(jal|fail)|ट्रांसफार्मर\s*जल|aspatal\s*band|अस्पताल\s*बंद|"
    r"primary\s*school|प्राथमिक\s*विद्यालय|hospital|अस्पताल|anganwadi|आंगनवाड़ी)"
)


@dataclass(frozen=True)
class RoutingDecision:
    """Computed priority, urgency score, SLA deadline, optional auto-assignee & cluster info."""

    priority: str
    urgency_score: int
    sla_due_at: datetime
    assignee_id: UUID | None
    cluster_id: UUID | None
    cluster_size: int
    auto_assigned: bool
    triage_metadata: dict[str, Any]


def fallback_priority_and_urgency(description: str, *, channel: str) -> tuple[str, int]:
    """Deterministic local priority/urgency evaluation when ai-service is offline."""
    if _LOCAL_URGENT_PATTERN.search(description):
        return "urgent", 92
    if _LOCAL_HIGH_PATTERN.search(description):
        return "high", 74
    if channel == "voice":
        return "normal", 50
    return "normal", 42


async def select_least_loaded_assignee(
    session: AsyncSession,
    *,
    tenant_id: UUID,
) -> UUID | None:
    """Pick the active FIELD_WORKER in the tenant with the fewest open assigned grievances."""
    open_count = (
        select(
            Grievance.assignee_id.label("uid"),
            func.count(Grievance.id).label("cnt"),
        )
        .where(
            Grievance.tenant_id == tenant_id,
            Grievance.assignee_id.is_not(None),
            Grievance.status.in_(("SUBMITTED", "ASSIGNED", "IN_PROGRESS", "REOPENED")),
        )
        .group_by(Grievance.assignee_id)
        .subquery()
    )
    stmt = (
        select(User.id)
        .outerjoin(open_count, open_count.c.uid == User.id)
        .where(
            User.tenant_id == tenant_id,
            User.role == Role.FIELD_WORKER.value,
            User.status == "active",
        )
        .order_by(func.coalesce(open_count.c.cnt, 0).asc(), User.created_at.asc())
        .limit(1)
    )
    return await session.scalar(stmt)


async def find_cluster_match(
    session: AsyncSession,
    *,
    tenant_id: UUID,
    latitude: float | None,
    longitude: float | None,
    embedding_vector: list[float] | None,
    embedding_model: str | None,
    now: datetime,
) -> tuple[UUID | None, int]:
    """Detect active nearby/semantic cluster parent ticket using PostGIS + pgvector."""
    if embedding_vector is None or len(embedding_vector) != 768 or not embedding_model:
        return None, 1
    cutoff = now - timedelta(days=14)
    cos_expr = 1.0 - GrievanceEmbedding.vector.cosine_distance(embedding_vector)
    stmt = (
        select(Grievance.id, Grievance.cluster_id, cos_expr.label("sim"))
        .join(GrievanceEmbedding, GrievanceEmbedding.grievance_id == Grievance.id)
        .where(
            Grievance.tenant_id == tenant_id,
            Grievance.status != "VERIFIED_CLOSED",
            Grievance.created_at >= cutoff,
            GrievanceEmbedding.embedding_model == embedding_model,
        )
    )
    if latitude is not None and longitude is not None:
        center = func.ST_GeogFromText(f"SRID=4326;POINT({longitude} {latitude})")
        stmt = stmt.where(
            Grievance.location.is_not(None),
            func.ST_DWithin(Grievance.location, center, 500.0),
        )
    stmt = stmt.order_by(cos_expr.desc()).limit(1)
    row = (await session.execute(stmt)).one_or_none()
    if row is None or float(row[2]) < 0.86:
        return None, 1

    root_id = row[1] if row[1] is not None else row[0]
    existing_count = await session.scalar(
        select(func.count(Grievance.id)).where(
            Grievance.tenant_id == tenant_id,
            (Grievance.id == root_id) | (Grievance.cluster_id == root_id),
        )
    )
    return root_id, int(existing_count or 1) + 1


async def compute_routing_decision(
    session: AsyncSession,
    *,
    tenant_id: UUID,
    description: str,
    channel: str,
    resolved_category: str,
    department_id: UUID | None,
    latitude: float | None,
    longitude: float | None,
    triage_result: AiTriageResult | None,
    embedding_vector: list[float] | None,
    embedding_model: str | None,
    now: datetime | None = None,
) -> RoutingDecision:
    """Combine AI triage, cluster boosting, SLA window, and Option A least-loaded forwarding."""
    ts = now or datetime.now(UTC)
    if triage_result is not None:
        priority = triage_result.priority
        urgency_score = triage_result.urgency_score
        sla_hours = triage_result.recommended_sla_hours or SLA_HOURS_BY_PRIORITY.get(priority, 72)
        confidence = triage_result.confidence
        triage_meta: dict[str, Any] = {
            "category": triage_result.category,
            "secondary_categories": triage_result.secondary_categories,
            "sub_issue": triage_result.sub_issue,
            "priority": triage_result.priority,
            "urgency_score": triage_result.urgency_score,
            "confidence": triage_result.confidence,
            "detected_language": triage_result.detected_language,
            "safety_flags": triage_result.safety_flags,
            "bilingual_summary_en": triage_result.bilingual_summary_en,
            "bilingual_summary_hi": triage_result.bilingual_summary_hi,
            "suggested_checklist": triage_result.suggested_checklist,
            "rationale": triage_result.rationale,
            "triage_provider": triage_result.triage_provider,
            "recommended_sla_hours": sla_hours,
        }
    else:
        priority, urgency_score = fallback_priority_and_urgency(description, channel=channel)
        sla_hours = SLA_HOURS_BY_PRIORITY.get(priority, 72)
        cls_local = classify_grievance_text(description)
        confidence = cls_local.confidence
        triage_meta = {
            "category": resolved_category,
            "secondary_categories": [],
            "priority": priority,
            "urgency_score": urgency_score,
            "confidence": confidence,
            "safety_flags": [],
            "suggested_checklist": [
                "Inspect reported site and capture geotagged photo",
                "Verify issue resolution with complainant",
            ],
            "rationale": f"Local rule fallback ({priority} priority)",
            "triage_provider": "rule-fallback-v1",
            "recommended_sla_hours": sla_hours,
        }

    cluster_id, cluster_size = await find_cluster_match(
        session,
        tenant_id=tenant_id,
        latitude=latitude,
        longitude=longitude,
        embedding_vector=embedding_vector,
        embedding_model=embedding_model,
        now=ts,
    )
    if cluster_size >= 3 and priority in {"normal", "low"}:
        priority = "high"
        urgency_score = max(urgency_score, 75)
        sla_hours = SLA_HOURS_BY_PRIORITY["high"]
        triage_meta["cluster_escalated"] = True

    triage_meta["cluster_size"] = cluster_size
    sla_due_at = ts + timedelta(hours=sla_hours)

    # Option A auto-forwarding: only when ai-service confidence >= threshold and staff exist
    assignee_id: UUID | None = None
    auto_assigned = False
    if (
        triage_result is not None
        and confidence >= AUTO_FORWARD_CONFIDENCE_THRESHOLD
        and department_id is not None
    ):
        assignee_id = await select_least_loaded_assignee(session, tenant_id=tenant_id)
        auto_assigned = assignee_id is not None

    return RoutingDecision(
        priority=priority,
        urgency_score=urgency_score,
        sla_due_at=sla_due_at,
        assignee_id=assignee_id,
        cluster_id=cluster_id,
        cluster_size=cluster_size,
        auto_assigned=auto_assigned,
        triage_metadata=triage_meta,
    )
