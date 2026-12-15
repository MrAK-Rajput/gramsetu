"""Deterministic post-generation citation & numeric fact verifier for RAG outputs."""

import re
import unicodedata
from dataclasses import dataclass

from app.rag.ingest import IndexedChunk
from app.rag.safety import check_output_safety

_NUMBER_RE = re.compile(r"\b\d+(?:[.,]\d+)?\b")
_STOPWORDS = frozenset(
    {
        "the",
        "and",
        "for",
        "with",
        "from",
        "that",
        "this",
        "under",
        "are",
        "was",
        "were",
        "into",
        "have",
        "has",
        "per",
        "के",
        "की",
        "का",
        "में",
        "से",
        "को",
        "है",
        "हैं",
        "और",
        "तथा",
        "पर",
    }
)


@dataclass(frozen=True)
class CandidateClaim:
    """Single synthesized factual claim linked to a passage reference."""

    statement: str
    passage_ref: str


@dataclass(frozen=True)
class GroundedVerificationResult:
    """Verified answer text and exact cited passages (or None if rejected)."""

    verified_answer: str | None
    cited_chunks: list[IndexedChunk]
    rejected_reason: str | None = None


def _extract_numbers(text: str) -> set[str]:
    return {
        m.group(0).replace(",", "") for m in _NUMBER_RE.finditer(unicodedata.normalize("NFC", text))
    }


def _lexical_overlap_ok(statement: str, source_text: str) -> bool:
    stmt_tokens = {
        tok
        for tok in re.findall(r"[a-z0-9\u0900-\u097F]+", statement.lower())
        if len(tok) >= 2 and tok not in _STOPWORDS
    }
    if not stmt_tokens:
        return False
    src_lower = unicodedata.normalize("NFC", source_text).lower()
    src_tokens = set(re.findall(r"[a-z0-9\u0900-\u097F]+", src_lower))
    overlap = stmt_tokens & src_tokens
    return len(overlap) >= 1


def verify_grounded_claims(
    *,
    claims: list[CandidateClaim],
    retrieved_chunks: list[IndexedChunk],
) -> GroundedVerificationResult:
    """Keep only claims whose passage_ref, numbers, and safety pass against retrieved chunks."""
    by_ref = {chunk.passage_ref: chunk for chunk in retrieved_chunks}
    verified_statements: list[str] = []
    cited_ordered: list[IndexedChunk] = []
    seen_refs: set[str] = set()

    for claim in claims:
        stmt = unicodedata.normalize("NFC", claim.statement).strip()
        if not stmt:
            continue
        chunk = by_ref.get(claim.passage_ref)
        if chunk is None:
            continue
        if not check_output_safety(stmt).allowed:
            return GroundedVerificationResult(
                verified_answer=None,
                cited_chunks=[],
                rejected_reason="Safety violation in generated claim",
            )
        # Reject fabricated numeric facts (amounts, dosages, days, standards) not in cited passage
        stmt_nums = _extract_numbers(stmt)
        src_nums = _extract_numbers(f"{chunk.title} {chunk.text}")
        if not stmt_nums.issubset(src_nums):
            continue
        if not _lexical_overlap_ok(stmt, f"{chunk.title} {chunk.text}"):
            continue

        verified_statements.append(f"{stmt} [{chunk.passage_ref}]")
        if chunk.passage_ref not in seen_refs:
            seen_refs.add(chunk.passage_ref)
            cited_ordered.append(chunk)

    if not verified_statements:
        return GroundedVerificationResult(
            verified_answer=None,
            cited_chunks=[],
            rejected_reason="No claims passed citation & numeric grounding check",
        )
    return GroundedVerificationResult(
        verified_answer=" ".join(verified_statements),
        cited_chunks=cited_ordered,
    )
