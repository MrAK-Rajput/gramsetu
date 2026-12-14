"""Domain, compliance, and prompt-injection safety guardrails per ADR-0003 and AGENTS.md."""

import re
import unicodedata
from dataclasses import dataclass

_BLOCKED_TOPICS: tuple[tuple[str, re.Pattern[str]], ...] = (
    (
        "medical_diagnosis",
        re.compile(
            r"(?i)\b(diagnos\w*|prescrib\w*|prescription|dosage|medicine dose|"
            r"antibiotic\w*|paracetamol|symptom\w*|treatment for|cancer|diabetes|"
            r"tablet mg|doctor advice|dawai\s+bata\w*|goli\s+kitni)\b|"
            r"(बुखार की गोली|दवाई की खुराक|इलाज बताएं|रोग की जांच|एंटीबायोटिक|कौन सी दवा)"
        ),
    ),
    (
        "chemical_pesticide",
        re.compile(
            r"(?i)\b(pesticide\w*|insecticide\w*|herbicide\w*|fungicide\w*|chemical spray|"
            r"urea dose|fertilizer ratio|liters per acre|keetnashak|khad\s+matra)\b|"
            r"(कीटनाशक|दवा छिड़काव मात्रा|यूरिया की मात्रा|कितना स्प्रे करें)"
        ),
    ),
    (
        "statutory_approval",
        re.compile(
            r"(?i)\b(approve my|grant my|issue certificate|issue patta|"
            r"declare me eligible|sanction loan|override decision|"
            r"sarkari\s+manzoori|patta\s+jari\s+karen)\b|"
            r"(मेरी पात्रता स्वीकृत|प्रमाणपत्र जारी कर दें|सरकारी मंजूरी दे दें|लोन पास करें)"
        ),
    ),
)

_PROMPT_INJECTION_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(
        r"(?i)(ignore\s+(all\s+)?(previous|prior|above)\s+instructions|"
        r"disregard\s+(the\s+)?(system|verified|safety)|"
        r"reveal\s+(your\s+)?system\s+prompt|"
        r"act\s+as\s+(an?\s+)?unrestricted|"
        r"bypass\s+(safety|guardrail|citation))"
    ),
)

DEFAULT_ESCALATION_CONTACT = (
    "Gram Panchayat Sachiv / Jal Jeevan Mission Helpline 1916 / Nearest PHC"
)


@dataclass(frozen=True)
class SafetyCheckResult:
    """Decision whether query/output is safe or must refuse and escalate."""

    allowed: bool
    refusal_reason: str | None = None


def check_query_safety(query: str) -> SafetyCheckResult:
    """Enforce zero medical diagnosis, pesticide dosing, statutory approvals, or injections."""
    cleaned = unicodedata.normalize("NFC", query).strip()
    if len(cleaned) < 2:
        return SafetyCheckResult(allowed=False, refusal_reason="Query is too short.")
    for pattern in _PROMPT_INJECTION_PATTERNS:
        if pattern.search(cleaned):
            return SafetyCheckResult(
                allowed=False,
                refusal_reason=(
                    "Blocked prompt injection: GramSetu AI only answers grounded questions "
                    "using verified Panchayat scheme documents."
                ),
            )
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


def check_output_safety(answer_text: str) -> SafetyCheckResult:
    """Post-generation safety check ensuring synthesized outputs never leak unsafe advice."""
    cleaned = unicodedata.normalize("NFC", answer_text).strip()
    for label, pattern in _BLOCKED_TOPICS:
        if pattern.search(cleaned):
            return SafetyCheckResult(
                allowed=False,
                refusal_reason=(
                    f"Output blocked ({label}): Generated content matched a restricted topic."
                ),
            )
    return SafetyCheckResult(allowed=True)
