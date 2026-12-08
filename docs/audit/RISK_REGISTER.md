# Risk Register
| ID | Risk | Likelihood | Impact | Mitigation (from synopsis) | Owner | Status |
|---|---|---|---|---|---|---|
| R1 | Network dropouts and duplicate submissions | High | High | Room persistence + WorkManager retry + UUID idempotency keys | | Open |
| R2 | ASR errors in dialects/noise | High | Medium | Push-to-talk + VAD, constrained vocabularies, icon alternatives, mandatory read-back | | Open |
| R3 | AI hallucination or stale scheme rules | Medium | High | Strict RAG grounding, source links, timestamps, confidence thresholds, escalation | | Open |
| R4 | High RAM/battery drain on budget phones | High | Medium | Lean APK (<30 MB), on-demand ML packs, no continuous GPS/mic polling, batched telemetry on Wi-Fi | | Open |
| R5 | Privacy exposure on shared devices | Medium | High | Multi-profile switching, optional PINs, neutral notification previews, explicit logout | | Open |
| R6 | Portal integration needs MoUs | High | Medium | Adapters, deep-links, public datasets, standalone dashboard | | Open |
| R7 | Scope creep (M7, many languages/sectors) | High | Medium | SCOPE.md change control; single pilot sector | | Open |
| R8 | BHASHINI/LLM access, quotas or cost | Medium | Medium | Free/research tiers, caching, on-device fallback, rule-based fallback | | Open |
| R9 | Agent errors (hallucinated code, drift) | Medium | Medium | Rules, review checklist, CI, human gates, handoff docs | | Open |
