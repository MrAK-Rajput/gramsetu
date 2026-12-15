"""Agentic grievance triage endpoint (`POST /v1/ai/triage-grievance`)."""

from typing import Annotated

from fastapi import APIRouter, Depends, Request

from app.core.security import verify_internal_api_key
from app.schemas.ai import TriageRequest, TriageResponse
from app.triage.agent import GrievanceTriageAgent

router = APIRouter(prefix="/ai", tags=["triage"])


def get_triage_agent(request: Request) -> GrievanceTriageAgent:
    """Resolve GrievanceTriageAgent on FastAPI application state."""
    return request.app.state.triage_agent  # type: ignore[no-any-return]


@router.post("/triage-grievance", response_model=TriageResponse)
async def triage_grievance(
    payload: TriageRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    agent: Annotated[GrievanceTriageAgent, Depends(get_triage_agent)],
) -> TriageResponse:
    """Run hazard pre-screen, bilingual ML classification, and conditional Gemini triage."""
    result = await agent.assess(
        description=payload.description,
        channel=payload.channel,
        deep_triage=payload.deep_triage,
    )
    return TriageResponse(
        category=result.category,
        secondary_categories=result.secondary_categories,
        department_name=result.department_name,
        priority=result.priority,
        urgency_score=result.urgency_score,
        recommended_sla_hours=result.recommended_sla_hours,
        detected_language=result.detected_language,
        confidence=result.confidence,
        sub_issue=result.sub_issue,
        safety_flags=result.safety_flags,
        bilingual_summary_en=result.bilingual_summary_en,
        bilingual_summary_hi=result.bilingual_summary_hi,
        suggested_checklist=result.suggested_checklist,
        rationale=result.rationale,
        triage_provider=result.triage_provider,
        pii_redacted_count=result.pii_redacted_count,
        matched_rules=result.matched_rules,
    )
