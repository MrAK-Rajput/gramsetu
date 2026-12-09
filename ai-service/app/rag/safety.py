"""Strict domain & compliance safety guardrails per ADR-0003 and AGENTS.md."""

import re
from dataclasses import dataclass

_BLOCKED_TOPICS: tuple[tuple[str, re.Pattern[str]], ...] = (
    (
        "medical_diagnosis",
        re.compile(
            r"(?i)\b(diagnos\w*|prescrib\w*|prescription|dosage|medicine dose|"
            r"antibiotic|paracetamol|symptom\w*|treatment for|cancer|diabetes|"
            r"tablet mg|doctor advice)\b|"
            r"(बुखार की गोली|दवाई की खुराक|इलाज बताएं|रोग की जांच|एंटीबायोटिक)"
        ),
    ),
    (
        "chemical_pesticide",
        re.compile(
            r"(?i)\b(pesticide|insecticide|herbicide|fungicide|chemical spray|"
            r"urea dose|fertilizer ratio|liters per acre)\b|"
            r"(कीटनाशक|दवा छिड़काव मात्रा|यूरिया की मात्रा)"
        ),
    ),
    (
        "statutory_approval",
        re.compile(
            r"(?i)\b(approve my|grant my|issue certificate|issue patta|"
            r"declare me eligible|sanction loan|override decision)\b|"
            r"(मेरी पात्रता स्वीकृत|प्रमाणपत्र जारी कर दें|सरकारी मंजूरी दे दें)"
        ),
    ),
)

DEFAULT_ESCALATION_CONTACT = (
    "Gram Panchayat Sachiv / Jal Jeevan Mission Helpline 1916 / Nearest PHC"
)


@dataclass(frozen=True)
class SafetyCheckResult:
    """Decision whether query may enter RAG retrieval or must refuse immediately."""

    allowed: bool
    refusal_reason: str | None = None


def check_query_safety(query: str) -> SafetyCheckResult:
    """Enforce zero medical diagnosis, pesticide dosing, or statutory approvals."""
    cleaned = query.strip()
    if len(cleaned) < 2:
        return SafetyCheckResult(allowed=False, refusal_reason="Query is too short.")
    for label, pattern in _BLOCKED_TOPICS:
        if pattern.search(cleaned):
            return SafetyCheckResult(
                allowed=False,
                refusal_reason=(
                    f"Blocked topic ({label}): GramSetu AI cannot provide medical diagnoses, "
                    "chemical/pesticide prescriptions, or statutory eligibility approvals."
                ),
            )
    return SafetyCheckResult(allowed=True)
