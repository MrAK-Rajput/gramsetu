"""Bounded multi-stage grievance triage agent (Hazard Screen -> ML -> Free-tier Gemini JSON)."""

import asyncio
import logging
import re
import unicodedata
from dataclasses import dataclass, field
from typing import Literal

from google import genai
from google.genai import types
from pydantic import BaseModel, Field

from app.classifier.nlp_classifier import (
    CATEGORY_DEPARTMENT_MAP,
    BilingualNlpClassifier,
)
from app.core.config import AiSettings
from app.pii.scrubber import scrub_pii

logger = logging.getLogger(__name__)

PriorityLevel = Literal["urgent", "high", "normal", "low"]
CategoryName = Literal["water", "sanitation", "roads", "electricity", "health", "general"]

SLA_HOURS_BY_PRIORITY: dict[PriorityLevel, int] = {
    "urgent": 4,
    "high": 24,
    "normal": 72,
    "low": 168,
}

# Deterministic life-safety / public-health emergency triggers that LLM cannot downgrade
_HAZARD_RULES: tuple[tuple[str, CategoryName, PriorityLevel, int, re.Pattern[str]], ...] = (
    (
        "electrocution_hazard",
        "electricity",
        "urgent",
        95,
        re.compile(
            r"(?i)(live\s*(electric)?\s*wire|hanging\s*wire|transformer\s*(spark|fire|blast|burn)|"
            r"electrocution|current\s*lag|taar\s*(toot|latak)|sparking|चिंगारी|जीवित\s*तार|"
            r"तार\s*टूटकर\s*लटक|खंभे\s*में\s*करंट)"
        ),
    ),
    (
        "drinking_water_contamination_outbreak",
        "water",
        "urgent",
        92,
        re.compile(
            r"(?i)(contaminated\s*(drinking|tap)?\s*water|diarrhea\s*outbreak|cholera|"
            r"sewage\s*(in|mixing)\s*water|ganda\s*pani\s*peene\s*se|दूषित\s*पानी\s*से|"
            r"गंदे\s*पानी\s*से\s*(बीमार|दस्त))"
        ),
    ),
    (
        "structural_collapse_accident",
        "roads",
        "urgent",
        90,
        re.compile(
            r"(?i)(bridge\s*collaps|culvert\s*collaps|ambulance\s*(stuck|blocked)|"
            r"puliya\s*(toot|gir)|पुलिया\s*टूट|स्लैब\s*टूटकर\s*गिर|एंबुलेंस\s*नहीं\s*आ\s*पा)"
        ),
    ),
    (
        "multi_day_utility_outage",
        "water",
        "high",
        74,
        re.compile(
            r"(?i)(no\s*water\s*for\s*[3-9]\d*\s*days|three\s*days|four\s*days|"
            r"[3-9]\d*\s*din\s*se|teen\s*din\s*se|char\s*din\s*se|"
            r"तीन\s*दिन\s*से\s*खराब|कई\s*दिनों\s*से|"
            r"transformer\s*(jal|burn|fail)|ट्रांसफार्मर\s*जल|"
            r"aspatal\s*band|अस्पताल\s*बंद|doctor\s*(absent|nahi)|"
            r"primary\s*school|प्राथमिक\s*विद्यालय|hospital|अस्पताल|anganwadi|आंगनवाड़ी)"
        ),
    ),
)

_PRIORITY_RANK: dict[PriorityLevel, int] = {"low": 1, "normal": 2, "high": 3, "urgent": 4}

_DEFAULT_CHECKLISTS: dict[str, list[str]] = {
    "water": [
        "Inspect handpump/pipeline source and log GPS photo",
        "Test free residual chlorine with FTK if drinking water issue",
    ],
    "sanitation": [
        "Verify drain/waste blockage location and capture before/after photos",
        "Arrange desilting or sanitation sweep and confirm greywater clearance",
    ],
    "roads": [
        "Measure damage/waterlogging hazard width and capture geotagged photo",
        "Place warning markers if culvert/slab poses night traffic danger",
    ],
    "electricity": [
        "Maintain safe distance from downed conductors; isolate LT line if sparking",
        "Log pole/transformer ID and escalate to DISCOM lineman",
    ],
    "health": [
        "Check PHC/Anganwadi staff attendance and medicine stock register",
        "Coordinate fogging/health camp schedule with ANM and Pradhan",
    ],
    "general": [
        "Verify applicant documents at Panchayat Sachivalaya",
        "Update citizen status timeline and target resolution note",
    ],
}


class GeminiTriageSchema(BaseModel):
    """Schema-constrained JSON output from free-tier Gemini 3.5 Flash-Lite triage agent."""

    primary_category: CategoryName
    secondary_categories: list[CategoryName] = Field(default_factory=list)
    sub_issue: str = Field(max_length=80)
    urgency_score: int = Field(ge=0, le=100)
    priority: PriorityLevel
    detected_language: str = Field(max_length=12)
    bilingual_summary_en: str = Field(max_length=240)
    bilingual_summary_hi: str = Field(max_length=240)
    suggested_checklist: list[str] = Field(default_factory=list)
    rationale: str = Field(max_length=240)


@dataclass(frozen=True)
class TriageAssessment:
    """Complete structured AI triage assessment returned to GramSetu backend."""

    category: str
    secondary_categories: list[str]
    department_name: str
    priority: PriorityLevel
    urgency_score: int
    recommended_sla_hours: int
    detected_language: str
    confidence: float
    sub_issue: str
    safety_flags: list[str]
    bilingual_summary_en: str
    bilingual_summary_hi: str
    suggested_checklist: list[str]
    rationale: str
    triage_provider: str
    pii_redacted_count: int = 0
    matched_rules: list[str] = field(default_factory=list)


def _detect_language(text: str) -> str:
    has_devanagari = any("\u0900" <= ch <= "\u097f" for ch in text)
    has_latin = any("a" <= ch.lower() <= "z" for ch in text)
    if has_devanagari and has_latin:
        return "hi-en"
    if has_devanagari:
        return "hi"
    return "en"


def _priority_from_score(score: int) -> PriorityLevel:
    if score >= 82:
        return "urgent"
    if score >= 62:
        return "high"
    if score >= 30:
        return "normal"
    return "low"


class GrievanceTriageAgent:
    """Multi-stage triage agent: PII scrub -> Hazard Screen -> Bilingual ML -> Optional Gemini."""

    _SYSTEM_INSTRUCTION = (
        "You are a rural civic grievance triage analyst for an Indian Gram Panchayat. "
        "Analyze the PII-redacted complaint carefully (English, Hindi Devanagari, or Hinglish). "
        "Classify into the best `primary_category` among `water`, `sanitation`, `roads`, "
        "`electricity`, `health`, `general`, list any `secondary_categories`, score "
        "`urgency_score` (0-100) and `priority` (`urgent` for life safety, health outbreaks, or "
        "live wires; `high` for utility breakdown >=3 days or schools/clinics; `normal` for "
        "routine service repair; `low` for minor inquiries). Provide concise redacted summaries "
        "in English and Hindi Devanagari, plus 2 concrete field-verification checklist items."
    )

    def __init__(self, settings: AiSettings, classifier: BilingualNlpClassifier) -> None:
        self._settings = settings
        self._classifier = classifier

    async def assess(
        self,
        *,
        description: str,
        channel: str = "app",
        deep_triage: bool = False,
    ) -> TriageAssessment:
        """Analyze complaint text into category, priority, SLA hours, safety flags & checklist."""
        normalized = unicodedata.normalize("NFC", description).strip()
        scrubbed = scrub_pii(normalized)
        clean_text = scrubbed.scrubbed_text
        detected_lang = _detect_language(clean_text)

        # Stage 1: Deterministic hazard pre-screen
        safety_flags: list[str] = []
        hazard_priority: PriorityLevel | None = None
        hazard_urgency = 45
        hazard_category: CategoryName | None = None

        for flag_name, flag_cat, flag_prio, flag_score, pattern in _HAZARD_RULES:
            if pattern.search(clean_text):
                safety_flags.append(flag_name)
                if (
                    hazard_priority is None
                    or _PRIORITY_RANK[flag_prio] > _PRIORITY_RANK[hazard_priority]
                ):
                    hazard_priority = flag_prio
                    hazard_category = flag_cat
                hazard_urgency = max(hazard_urgency, flag_score)

        # Stage 2: Expanded bilingual + Hinglish ML classifier
        ml_pred = self._classifier.predict(clean_text)
        final_category = ml_pred.category
        secondary = list(ml_pred.secondary_categories)
        confidence = ml_pred.confidence

        # Hazard reinforces category when low confidence or life-safety electrical issue
        if (
            hazard_priority == "urgent"
            and hazard_category is not None
            and (confidence < 0.70 or hazard_category == "electricity")
        ):
            if final_category != hazard_category and final_category not in secondary:
                secondary.insert(0, final_category)
            final_category = hazard_category

        urgency_score = hazard_urgency if hazard_priority else (52 if channel == "voice" else 42)
        if ml_pred.category in {"water", "electricity"} and urgency_score < 55:
            urgency_score = 55
        if ml_pred.category == "general" and not safety_flags:
            urgency_score = 35
        priority: PriorityLevel = hazard_priority or _priority_from_score(urgency_score)
        sub_issue = f"{final_category}_service_request"
        summary_en = clean_text[:180]
        summary_hi = clean_text[:180]
        checklist = list(_DEFAULT_CHECKLISTS.get(final_category, _DEFAULT_CHECKLISTS["general"]))
        rationale = f"ML classified '{final_category}' ({confidence:.0%})" + (
            f"; hazard flags: {', '.join(safety_flags)}" if safety_flags else ""
        )
        provider = ml_pred.classifier_version

        # Stage 3: Conditional free-tier Gemini 3.5 Flash-Lite structured triage
        api_key = self._settings.effective_llm_api_key
        should_call_llm = bool(
            api_key
            and self._settings.llm_provider == "gemini"
            and (
                deep_triage
                or confidence < self._settings.triage_llm_confidence_threshold
                or len(secondary) > 0
            )
        )
        if should_call_llm:
            llm_out = await self._call_gemini_triage(clean_text=clean_text, api_key=api_key)
            if llm_out is not None:
                # Preserve deterministic life-safety hazard floor
                if (
                    hazard_priority == "urgent"
                    and _PRIORITY_RANK[llm_out.priority] < _PRIORITY_RANK["urgent"]
                ):
                    priority = "urgent"
                    urgency_score = max(hazard_urgency, llm_out.urgency_score)
                else:
                    priority = llm_out.priority
                    urgency_score = max(
                        urgency_score if hazard_priority else 0, llm_out.urgency_score
                    )

                if not hazard_priority or hazard_priority == "high":
                    final_category = llm_out.primary_category
                secondary = [str(c) for c in llm_out.secondary_categories if c != final_category][
                    :2
                ]
                sub_issue = llm_out.sub_issue
                detected_lang = llm_out.detected_language or detected_lang
                summary_en = llm_out.bilingual_summary_en
                summary_hi = llm_out.bilingual_summary_hi
                if llm_out.suggested_checklist:
                    checklist = llm_out.suggested_checklist[:4]
                rationale = llm_out.rationale
                confidence = max(confidence, 0.85 if not safety_flags else 0.92)
                provider = f"gemini-triage:{self._settings.triage_model_name}"

        sla_hours = SLA_HOURS_BY_PRIORITY[priority]
        department_name = CATEGORY_DEPARTMENT_MAP.get(final_category, "Panchayat Secretariat")
        return TriageAssessment(
            category=final_category,
            secondary_categories=secondary,
            department_name=department_name,
            priority=priority,
            urgency_score=min(100, max(0, urgency_score)),
            recommended_sla_hours=sla_hours,
            detected_language=detected_lang,
            confidence=round(min(0.99, confidence), 4),
            sub_issue=sub_issue,
            safety_flags=safety_flags,
            bilingual_summary_en=summary_en,
            bilingual_summary_hi=summary_hi,
            suggested_checklist=checklist,
            rationale=rationale,
            triage_provider=provider,
            pii_redacted_count=scrubbed.redacted_count,
            matched_rules=[*safety_flags, *ml_pred.rule_hits],
        )

    async def _call_gemini_triage(
        self,
        *,
        clean_text: str,
        api_key: str,
    ) -> GeminiTriageSchema | None:
        client = genai.Client(api_key=api_key)
        config = types.GenerateContentConfig(
            system_instruction=self._SYSTEM_INSTRUCTION,
            response_mime_type="application/json",
            response_json_schema=GeminiTriageSchema.model_json_schema(),
            max_output_tokens=450,
        )
        for attempt in range(self._settings.gemini_max_retries + 1):
            try:
                response = await client.aio.models.generate_content(
                    model=self._settings.triage_model_name,
                    contents=f"<complaint>{clean_text[:3000]}</complaint>",
                    config=config,
                )
                raw = (response.text or "").strip()
                if raw:
                    return GeminiTriageSchema.model_validate_json(raw)
            except Exception as exc:  # noqa: BLE001 — degrade seamlessly to local ML+rules
                logger.warning("Gemini structured triage attempt %d failed: %s", attempt + 1, exc)
                if attempt < self._settings.gemini_max_retries:
                    await asyncio.sleep(0.35 * (2**attempt))
        return None
