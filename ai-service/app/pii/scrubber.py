"""Regex + structural PII scrubber for Indian phone, Aadhaar, PAN, email, name & address."""

import re
from dataclasses import dataclass

_PII_PATTERNS: tuple[tuple[str, re.Pattern[str], str], ...] = (
    (
        "aadhaar",
        re.compile(r"(?<!\d)\d{4}[\s-]?\d{4}[\s-]?\d{4}(?!\d)"),
        "[REDACTED_AADHAAR]",
    ),
    (
        "phone",
        re.compile(r"(?<!\d)(?:\+91[\s-]?|0)?[6-9]\d{9}(?!\d)"),
        "[REDACTED_PHONE]",
    ),
    (
        "pan",
        re.compile(r"\b[A-Z]{5}\d{4}[A-Z]\b"),
        "[REDACTED_PAN]",
    ),
    (
        "email",
        re.compile(r"[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}"),
        "[REDACTED_EMAIL]",
    ),
    (
        "name",
        re.compile(r"(?i)(?:name|naam|नाम)\s*[:\-]\s*[^\n,;।]{2,40}"),
        "[REDACTED_NAME]",
    ),
    (
        "address",
        re.compile(r"(?i)(?:address|pata|पता|house\s*no|मकान\s*नं\.?)\s*[:\-]\s*[^\n;।]{3,80}"),
        "[REDACTED_ADDRESS]",
    ),
)


@dataclass(frozen=True)
class ScrubResult:
    """Result of PII scrubbing prior to external LLM or speech/NMT API calls."""

    scrubbed_text: str
    redacted_types: list[str]
    redacted_count: int


def scrub_pii(text: str) -> ScrubResult:
    """Mask Indian PII entities deterministically while preserving non-PII civic context."""
    current = text
    redacted_types: list[str] = []
    redacted_count = 0
    for label, pattern, replacement in _PII_PATTERNS:
        current, hits = pattern.subn(replacement, current)
        if hits > 0:
            redacted_types.append(label)
            redacted_count += hits
    return ScrubResult(
        scrubbed_text=current,
        redacted_types=redacted_types,
        redacted_count=redacted_count,
    )
