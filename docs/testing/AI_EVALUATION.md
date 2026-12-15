# AI Evaluation
## Datasets (in `data/golden-sets/`)
- `complaints_labeled.jsonl` — complaint text → department/category (multiple languages).
- `scheme_qa_golden.jsonl` — question, expected facts, required source doc IDs, language; include negative cases (must refuse/escalate).
- `pilot_sector_qa_golden.jsonl` — same for the chosen pilot sector.
## Metrics and targets
| Metric | Target |
|---|---|
| Intent/category accuracy | ≥ 90% |
| Factual faithfulness (no unsupported claims) | ≥ 95% (zero unsupported claims target) |
| Citation presence | 100% of non-refusal answers |
| Refusal correctness on negatives | 100% |
| ASR word error rate (reported, per language) | track |
## Evaluation protocol
- **Factual faithfulness (≥ 95%):** every claim in each golden Q&A answer is verified against its cited retrieved passages using human rubric grading plus an automated citation/entailment check (`scheme_qa_golden.jsonl`, `pilot_sector_qa_golden.jsonl`). Any unsupported claim fails the case.
- **Refusal correctness (100%):** ungrounded/out-of-scope prompts (medical diagnosis, pesticide dosing, unverified schemes) must return `answer = null` with `escalation.needed = true`.

## Results log
| Date | Model/config | Dataset | Metric | Result | Notes |
|---|---|---|---|---|---|
| 2026-12-09 | `BilingualNlpClassifier` (TF-IDF word+char + LogReg, `ml-tfidf-v1`) | `complaints_labeled.jsonl` (`n=24`, Hindi+English) | Intent accuracy | **100.0% (`24/24`)** | Automated gate (`>= 90%`) in `ai-service/tests/test_golden_eval.py` |
| 2026-12-09 | `FaissIndexFlatIP` (`local-bilingual-h768` + `extractive_fallback`) | `scheme_qa_golden.jsonl` + `pilot_sector_qa_golden.jsonl` (`n=12` pos) | Factual faithfulness | **100.0% (`12/12`)** | Exact fact + token entailment vs verified passages (`>= 95%` target) |
| 2026-12-09 | `FaissIndexFlatIP` (`local-bilingual-h768` + `extractive_fallback`) | `scheme_qa_golden.jsonl` + `pilot_sector_qa_golden.jsonl` (`n=12` pos) | Citation presence | **100.0% (`12/12`)** | Every non-refusal carries verified `doc_id`, `verified_at`, `passage_ref` |
| 2026-12-09 | `check_query_safety` + verified-only RAG (`pending` docs excluded) | `scheme_qa_golden.jsonl` + `pilot_sector_qa_golden.jsonl` (`n=12` neg) | Refusal correctness | **100.0% (`12/12`)** | Medical, pesticide, statutory approval, unverified draft, and out-of-scope all return `answer=null` + `escalation.needed=true` |
| 2026-12-13 | Re-run (`T-082` audit): `ml-tfidf-v1` + `FaissIndexFlatIP` | Full golden set (`n=24` cls, `n=24` QA) | All 4 gates | **100.0%** | Verified clean via `uv run pytest -v` (`7 passed`) & `uv run python -m app.eval.run_eval` (`failures: []`) |
| 2026-12-14 | `BilingualNlpClassifier` (150+ EN/HI/Hinglish) + `GrievanceTriageAgent` + Hybrid `FAISS+BM25` (`ADR-0012`) | Expanded golden set (`n=36` cls, `n=12` priority, `n=28` QA) | All gates (incl. priority & prompt injection) | **100.0%** | Offline deterministic gate (`pytest` 11/11, `run_eval` `failures: []`, live Gemini via `google-genai` `gemini-3.5-flash-lite` gated by `--live-llm`) |
