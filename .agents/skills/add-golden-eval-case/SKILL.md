---
name: add-golden-eval-case
description: Add or update golden Q&A or complaint-classification evaluation cases and record results.
---
1. Add cases to `data/golden-sets/` (JSONL) with question, expected answer facts, required source doc IDs, and language.
2. Include negative cases where the correct behaviour is refusal/escalation.
3. Run the evaluation, record metrics and date in `docs/testing/AI_EVALUATION.md`.
4. Targets: >=90% intent accuracy; >=95% factual faithfulness (zero unsupported claims).
