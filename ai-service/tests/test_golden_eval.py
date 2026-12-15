"""Pytest gate enforcing golden dataset targets from docs/testing/AI_EVALUATION.md."""

from pathlib import Path

from app.eval.run_eval import run_golden_evaluation


async def test_golden_datasets_meet_all_quality_gates() -> None:
    """Enforce >=90% intent accuracy, >=95% faithfulness, 100% citations & 100% refusal."""
    summary = await run_golden_evaluation(
        golden_dir=Path("../data/golden-sets"),
        corpus_dir=Path("../data/rag-corpus"),
    )
    assert summary.complaint_total >= 36
    assert summary.qa_total >= 28
    assert summary.intent_accuracy >= 0.90, f"Intent acc failed: {summary.failures}"
    assert summary.priority_accuracy >= 0.90, f"Priority acc failed: {summary.failures}"
    assert summary.factual_faithfulness_rate >= 0.95, f"Faithfulness failed: {summary.failures}"
    assert summary.citation_presence_rate == 1.0, f"Citations failed: {summary.failures}"
    assert summary.refusal_correctness_rate == 1.0, f"Refusal failed: {summary.failures}"
