# AI safety and grounding rules
- The assistant answers only via RAG over curated, verified documents in `data/rag-corpus/`. No retrieved source → no answer; escalate to a human official/helpline instead.
- Every answer shows source title/link, document publication or verification date, and a confidence indicator. Respect confidence thresholds from `docs/architecture/AI_DESIGN.md`.
- Never give medical diagnoses, pesticide/chemical dosing prescriptions, legal rulings, or statutory approvals/eligibility decisions as final. Provide checklists and point to the official office.
- Scrub PII (names, phone numbers, Aadhaar-like numbers, exact addresses) before any external API/LLM call.
- Grievance routing must have a deterministic rule-based fallback that works when the AI service is down.
- Any change to prompts, retrieval, thresholds or the classifier must re-run the golden evaluation sets in `data/golden-sets/` and record results in `docs/testing/AI_EVALUATION.md`.
- Do not train on or store citizen voice/text beyond what `docs/audit/PRIVACY_AND_DATA.md` allows.
