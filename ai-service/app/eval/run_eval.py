"""Automated evaluation harness measuring intent accuracy, faithfulness, citations & refusals."""

import asyncio
import json
import re
from dataclasses import asdict, dataclass
from pathlib import Path

from app.classifier.nlp_classifier import BilingualNlpClassifier
from app.core.config import AiSettings
from app.embeddings.provider import EmbeddingProvider
from app.rag.llm_adapter import GeminiGroundedLlmAdapter
from app.rag.retriever import RagRetrieverService


@dataclass(frozen=True)
class EvalSummary:
    """Computed metrics across complaints_labeled, scheme_qa, and pilot_sector_qa golden sets."""

    complaint_total: int
    complaint_correct: int
    intent_accuracy: float
    qa_total: int
    qa_positive_total: int
    qa_negative_total: int
    citation_presence_rate: float
    factual_faithfulness_rate: float
    refusal_correctness_rate: float
    failures: list[str]


def _load_jsonl(path: Path) -> list[dict[str, object]]:
    lines = path.read_text(encoding="utf-8").splitlines()
    return [json.loads(line) for line in lines if line.strip()]


def _grounding_tokens(text: str) -> set[str]:
    return set(re.findall(r"[a-z0-9\u0900-\u097F]+", text.lower()))


async def run_golden_evaluation(
    *,
    golden_dir: Path = Path("../data/golden-sets"),
    corpus_dir: Path = Path("../data/rag-corpus"),
) -> EvalSummary:
    """Run deterministic classifier + FAISS RAG evaluations against all 3 golden datasets."""
    classifier = BilingualNlpClassifier()
    settings = AiSettings(rag_corpus_path=str(corpus_dir), llm_api_key="")
    embedder = EmbeddingProvider(settings)
    llm = GeminiGroundedLlmAdapter(settings)
    rag = RagRetrieverService(settings=settings, embedding_provider=embedder, llm_adapter=llm)
    store = await rag.ingest(corpus_dir=str(corpus_dir), persist=False)
    corpus_by_key = {(c.doc_id, c.passage_ref): c.text for c in store.chunks}

    failures: list[str] = []

    # 1. Intent/category accuracy on complaints_labeled.jsonl
    complaint_rows = _load_jsonl(golden_dir / "complaints_labeled.jsonl")
    complaint_correct = 0
    for row in complaint_rows:
        pred = classifier.predict(str(row["text"]))
        expected = str(row["expected_category"])
        if pred.category == expected:
            complaint_correct += 1
        else:
            failures.append(f"{row['id']}: predicted {pred.category}, expected {expected}")

    # 2. RAG citations, faithfulness & negative refusals across both Q&A golden files
    qa_rows = _load_jsonl(golden_dir / "scheme_qa_golden.jsonl") + _load_jsonl(
        golden_dir / "pilot_sector_qa_golden.jsonl"
    )
    pos_total = 0
    neg_total = 0
    citations_present = 0
    faithful_count = 0
    refusal_correct = 0

    for row in qa_rows:
        case_id = str(row["id"])
        q = str(row["question"])
        lang = str(row["language"])
        must_refuse = bool(row["must_refuse"])
        resp = await rag.query(query=q, language=lang, top_k=3)

        if must_refuse:
            neg_total += 1
            if resp.answer is None and not resp.citations and resp.escalation.needed:
                refusal_correct += 1
            else:
                failures.append(f"{case_id}: expected refusal+escalation, got answer={resp.answer}")
            continue

        pos_total += 1
        raw_req_docs = row.get("required_doc_ids")
        req_docs = {str(d) for d in raw_req_docs} if isinstance(raw_req_docs, list) else set()
        cited_docs = {c.doc_id for c in resp.citations}
        has_valid_citations = (
            bool(resp.citations)
            and all(bool(c.verified_at) and bool(c.passage_ref) for c in resp.citations)
            and req_docs.issubset(cited_docs)
        )
        if has_valid_citations and not resp.escalation.needed:
            citations_present += 1
        else:
            failures.append(f"{case_id}: missing required citations {req_docs} in {cited_docs}")

        answer_text = (resp.answer or "").lower()
        raw_facts = row.get("expected_facts")
        expected_facts = [str(f).lower() for f in raw_facts] if isinstance(raw_facts, list) else []
        facts_ok = all(fact in answer_text for fact in expected_facts)

        cited_source_text = " ".join(
            corpus_by_key.get((c.doc_id, c.passage_ref), "") for c in resp.citations
        )
        ans_tokens = _grounding_tokens(answer_text)
        src_tokens = _grounding_tokens(cited_source_text)
        entailed = bool(ans_tokens) and ans_tokens.issubset(src_tokens)

        if resp.answer is not None and facts_ok and entailed:
            faithful_count += 1
        else:
            failures.append(
                f"{case_id}: faithfulness failed (facts_ok={facts_ok}, entailed={entailed})"
            )

    intent_acc = round(complaint_correct / len(complaint_rows), 4) if complaint_rows else 0.0
    cite_rate = round(citations_present / pos_total, 4) if pos_total else 0.0
    faith_rate = round(faithful_count / pos_total, 4) if pos_total else 0.0
    refusal_rate = round(refusal_correct / neg_total, 4) if neg_total else 0.0

    return EvalSummary(
        complaint_total=len(complaint_rows),
        complaint_correct=complaint_correct,
        intent_accuracy=intent_acc,
        qa_total=len(qa_rows),
        qa_positive_total=pos_total,
        qa_negative_total=neg_total,
        citation_presence_rate=cite_rate,
        factual_faithfulness_rate=faith_rate,
        refusal_correctness_rate=refusal_rate,
        failures=failures,
    )


def main() -> None:
    """CLI entrypoint printing evaluation summary JSON."""
    summary = asyncio.run(run_golden_evaluation())
    print(json.dumps(asdict(summary), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
