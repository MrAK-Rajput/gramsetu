"""Deterministic bilingual rule-based grievance classifier (Phase 5 baseline)."""

import re
from dataclasses import dataclass

CATEGORY_DEPARTMENT_MAP: dict[str, str] = {
    "water": "Drinking Water & Sanitation",
    "sanitation": "Drinking Water & Sanitation",
    "roads": "Public Works & Drainage",
    "electricity": "Public Works & Drainage",
    "health": "Panchayat Secretariat",
    "general": "Panchayat Secretariat",
    "other": "Panchayat Secretariat",
}

_RULES: tuple[tuple[str, tuple[tuple[str, int], ...]], ...] = (
    (
        "water",
        (
            ("handpump", 3),
            ("hand pump", 3),
            ("borewell", 3),
            ("drinking water", 3),
            ("tap water", 3),
            ("water supply", 3),
            ("water tank", 3),
            ("pipeline leak", 3),
            ("pipe leak", 3),
            ("dirty water", 3),
            ("contaminated water", 3),
            ("chlorination", 2),
            ("tanker", 2),
            ("water", 1),
            ("pani", 2),
            ("paani", 2),
            ("nal", 2),
            ("हैंडपंप", 3),
            ("हैंड पंप", 3),
            ("पेयजल", 3),
            ("पीने का पानी", 3),
            ("गंदा पानी", 3),
            ("पाइपलाइन", 3),
            ("टंकी", 2),
            ("बोरवेल", 3),
            ("नल", 2),
            ("पानी", 2),
            ("जल", 1),
        ),
    ),
    (
        "sanitation",
        (
            ("drainage", 3),
            ("drain clogged", 3),
            ("blocked drain", 3),
            ("sewer", 3),
            ("garbage", 3),
            ("sanitation", 3),
            ("toilet", 3),
            ("open defecation", 3),
            ("sweeping", 2),
            ("waste collection", 3),
            ("foul smell", 2),
            ("drain", 2),
            ("kachra", 3),
            ("naali", 3),
            ("nali", 3),
            ("safai", 2),
            ("शौचालय", 3),
            ("नाली", 3),
            ("कचरा", 3),
            ("कूड़ा", 3),
            ("गंदगी", 3),
            ("सफाई", 2),
            ("बदबू", 2),
            ("सीवर", 3),
        ),
    ),
    (
        "roads",
        (
            ("pothole", 3),
            ("broken road", 3),
            ("damaged road", 3),
            ("road repair", 3),
            ("culvert", 3),
            ("bridge broken", 3),
            ("waterlogging", 3),
            ("muddy street", 3),
            ("road", 2),
            ("street", 1),
            ("kharanja", 3),
            ("sadak", 3),
            ("सड़क", 3),
            ("खड़ंजा", 3),
            ("गड्ढा", 3),
            ("गड्ढे", 3),
            ("पुलिया", 3),
            ("रास्ता", 2),
            ("जलभराव", 3),
            ("कीचड़", 2),
        ),
    ),
    (
        "electricity",
        (
            ("transformer", 3),
            ("streetlight", 3),
            ("street light", 3),
            ("electricity", 3),
            ("power cut", 3),
            ("no power", 3),
            ("blackout", 3),
            ("electric pole", 3),
            ("hanging wire", 3),
            ("low voltage", 3),
            ("voltage", 2),
            ("bijli", 3),
            ("बिजली", 3),
            ("ट्रांसफार्मर", 3),
            ("स्ट्रीट लाइट", 3),
            ("खंभा", 2),
            ("तार टूट", 3),
            ("वोल्टेज", 2),
            ("अंधेरा", 2),
        ),
    ),
    (
        "health",
        (
            ("anganwadi", 3),
            ("dispensary", 3),
            ("clinic", 3),
            ("hospital", 3),
            ("doctor", 2),
            ("medicine", 2),
            ("vaccine", 3),
            ("vaccination", 3),
            ("mosquito fogging", 3),
            ("fever", 2),
            ("health", 2),
            ("अस्पताल", 3),
            ("स्वास्थ्य", 3),
            ("दवाई", 3),
            ("दवा", 2),
            ("आंगनवाड़ी", 3),
            ("टीकाकरण", 3),
            ("बुखार", 2),
            ("मच्छर", 2),
        ),
    ),
    (
        "general",
        (
            ("ration card", 3),
            ("pension", 3),
            ("mgnrega", 3),
            ("job card", 3),
            ("birth certificate", 3),
            ("death certificate", 3),
            ("certificate", 2),
            ("awas yojana", 3),
            ("ration", 2),
            ("राशन", 3),
            ("पेंशन", 3),
            ("मनरेगा", 3),
            ("प्रमाणपत्र", 3),
            ("आवास", 2),
            ("कार्यालय", 2),
        ),
    ),
)


@dataclass(frozen=True)
class ClassificationResult:
    """Deterministic category prediction, confidence score, and target department."""

    category: str
    confidence: float
    department_name: str
    matched_rules: list[str]
    classifier_version: str = "rule-v1"


def _normalize(text: str) -> str:
    return re.sub(r"\s+", " ", text.lower()).strip()


def recommended_department_name(category: str) -> str:
    """Resolve the canonical seeded department name for a grievance category."""
    return CATEGORY_DEPARTMENT_MAP.get(category.strip().lower(), "Panchayat Secretariat")


def classify_grievance_text(text: str) -> ClassificationResult:
    """Classify Hindi/English grievance text deterministically without AI dependencies."""
    normalized = _normalize(text)
    if not normalized:
        return ClassificationResult(
            category="general",
            confidence=0.35,
            department_name=recommended_department_name("general"),
            matched_rules=[],
        )

    scores: dict[str, int] = {}
    matches: dict[str, list[str]] = {}
    for category, keyword_weights in _RULES:
        cat_score = 0
        cat_matches: list[str] = []
        for keyword, weight in keyword_weights:
            if " " in keyword or not keyword.isascii():
                hit = keyword in normalized
            else:
                hit = bool(re.search(rf"\b{re.escape(keyword)}\b", normalized))
            if hit:
                cat_score += weight
                cat_matches.append(keyword)
        scores[category] = cat_score
        matches[category] = cat_matches

    best_category = max(scores, key=lambda cat: scores[cat])
    best_score = scores[best_category]
    if best_score == 0:
        return ClassificationResult(
            category="general",
            confidence=0.35,
            department_name=recommended_department_name("general"),
            matched_rules=[],
        )

    total_score = sum(scores.values())
    dominance = best_score / total_score if total_score > 0 else 1.0
    confidence = round(min(0.99, 0.55 + 0.30 * dominance + min(best_score, 6) * 0.025), 2)
    return ClassificationResult(
        category=best_category,
        confidence=confidence,
        department_name=recommended_department_name(best_category),
        matched_rules=matches[best_category],
    )
