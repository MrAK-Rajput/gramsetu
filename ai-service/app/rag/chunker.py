"""Document text normalization, PyMuPDF PDF extraction, and section-aware overlapping chunker."""

import hashlib
import re
import unicodedata
from dataclasses import dataclass

import fitz  # pymupdf


@dataclass(frozen=True)
class ExtractedChunk:
    """Deterministic normalized chunk ready for DB storage and FAISS+BM25 indexing."""

    chunk_index: int
    passage_ref: str
    heading: str | None
    content_text: str
    content_sha256: str


def normalize_civic_text(text: str) -> str:
    """Apply Unicode NFC normalization (for Devanagari consistency) and clean whitespace."""
    normalized = unicodedata.normalize("NFC", text)
    normalized = normalized.replace("\r\n", "\n").replace("\r", "\n")
    normalized = re.sub(r"[ \t\u00a0]+", " ", normalized)
    normalized = re.sub(r"\n{3,}", "\n\n", normalized)
    return normalized.strip()


def extract_text_from_pdf_bytes(pdf_bytes: bytes) -> str:
    """Extract clean Unicode text across all pages of an official scheme/circular PDF."""
    if not pdf_bytes:
        return ""
    pages: list[str] = []
    with fitz.open(stream=pdf_bytes, filetype="pdf") as doc:
        for page_num, page in enumerate(doc, start=1):
            raw_text = str(page.get_text("text") or "").strip()
            if raw_text:
                pages.append(f"[Page {page_num}]\n{normalize_civic_text(raw_text)}")
    return "\n\n".join(pages).strip()


def _detect_heading(block: str) -> str | None:
    first_line = block.splitlines()[0].strip() if block else ""
    if not first_line:
        return None
    if first_line.startswith("#"):
        return first_line.lstrip("#").strip()[:220]
    if len(first_line) <= 100 and (
        first_line.startswith("[Page ")
        or re.match(r"^(?:Section|Clause|Chapter|अध्याय|धारा)\s+[\dA-Za-z.]+", first_line, re.I)
    ):
        return first_line[:220]
    return None


def chunk_document_text(
    *,
    doc_id: str,
    raw_text: str,
    max_chars: int = 900,
    overlap_chars: int = 140,
) -> list[ExtractedChunk]:
    """Split text into overlapping, heading-aware chunks with SHA-256 content hashes."""
    cleaned = normalize_civic_text(raw_text)
    if not cleaned:
        return []

    paragraphs = [p.strip() for p in re.split(r"\n{2,}", cleaned) if p.strip()]
    short_doc = re.sub(r"[^a-zA-Z0-9]", "", doc_id)[-8:] or "doc"

    raw_windows: list[tuple[str | None, str]] = []
    current_parts: list[str] = []
    current_len = 0
    current_heading: str | None = None

    for para in paragraphs:
        detected = _detect_heading(para)
        if detected:
            if current_parts:
                raw_windows.append((current_heading, "\n\n".join(current_parts)))
                current_parts = []
                current_len = 0
            current_heading = detected
            if para == detected or para.lstrip("# ").strip() == detected:
                continue

        # Handle unusually long single paragraphs by sentence/char slicing
        if len(para) > max_chars:
            if current_parts:
                raw_windows.append((current_heading, "\n\n".join(current_parts)))
                current_parts = []
                current_len = 0
            start = 0
            while start < len(para):
                end = min(len(para), start + max_chars)
                if end < len(para):
                    split_at = para.rfind(" ", start + int(max_chars * 0.6), end)
                    if split_at > start:
                        end = split_at
                slice_text = para[start:end].strip()
                if slice_text:
                    raw_windows.append((current_heading, slice_text))
                if end >= len(para):
                    break
                start = max(start + 1, end - overlap_chars)
            continue

        projected = current_len + len(para) + (2 if current_parts else 0)
        if projected > max_chars and current_parts:
            combined = "\n\n".join(current_parts)
            raw_windows.append((current_heading, combined))
            tail = combined[-overlap_chars:].strip() if overlap_chars > 0 else ""
            current_parts = [tail, para] if tail else [para]
            current_len = sum(len(x) for x in current_parts) + (2 if tail else 0)
        else:
            current_parts.append(para)
            current_len = projected

    if current_parts:
        raw_windows.append((current_heading, "\n\n".join(current_parts)))

    chunks: list[ExtractedChunk] = []
    for idx, (heading, content) in enumerate(raw_windows, start=1):
        text_body = (
            f"{heading}: {content}" if heading and not content.startswith(heading) else content
        )
        sha = hashlib.sha256(text_body.encode("utf-8")).hexdigest()
        chunks.append(
            ExtractedChunk(
                chunk_index=idx,
                passage_ref=f"{short_doc}-p{idx}",
                heading=heading,
                content_text=text_body,
                content_sha256=sha,
            )
        )
    return chunks
