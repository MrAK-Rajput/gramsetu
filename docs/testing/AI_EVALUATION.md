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
## Results log
| Date | Model/config | Dataset | Metric | Result | Notes |
|---|---|---|---|---|---|
