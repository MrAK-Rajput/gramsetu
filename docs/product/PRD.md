# Product Requirements Document — GramSetu

Source: `source/Smart_Village_Minor_Project_Synopsis.pdf`. Confirmed by human review in T-001/T-002 (`D-001`…`D-013`).

## 1. Problem
Rural governance services in India are spread across platforms (eGramSwaraj, Meri Panchayat, UMANG, DigiLocker, eSanjeevani, Agmarknet). Although 4G coverage has expanded, rural internet density lags urban areas, and residents face intermittent connectivity, shared household smartphones, low digital literacy and dialect diversity. Existing portals are web-based, online-dependent, text-heavy and siloed. Citizens often do not know which department owns a local issue, what documents a scheme needs, or how to track a verbal complaint.

## 2. Solution
A unified, offline-first, voice-assisted front door and workflow-coordination layer at Gram Panchayat level. It simplifies service discovery, enables offline complaint/inspection logging with deterministic synchronisation, provides grounded retrieval-based local-language Q&A, and connects residents to accountable village responders. It does not replace statutory portals.

## 3. Users and personas
| Persona | Needs |
|---|---|
| Resident (low-literacy) | Voice + icon navigation, read-aloud, read-back confirmation, tracking ID, works offline |
| Shared-device household member | Own PIN-protected profile, private notifications, quick profile switch |
| Sahayak (village volunteer / CSC operator) | Assisted mode to file/track on behalf of others, with consent capture |
| Field worker (panchayat staff) | Offline inspection tasks, evidence capture (photo, GPS), later sync |
| Panchayat official / admin | Web console to assign tickets, publish notices, see resolution metrics |
| Content verifier | Verifies scheme/advisory documents before they enter the RAG corpus |

## 4. Objectives (from synopsis)
1. Unified village information and notice hub (offline-cached, audio read-aloud).
2. End-to-end offline grievance lifecycle (voice/text/photo/geotag; tracking ID on sync; status through resolution and citizen verification).
3. Conversational scheme and advisory RAG assistant (domain-restricted, citation-backed, local language).
4. Field-worker and Panchayat admin workflows (offline inspection mode + web dashboard).
5. Hardware-tiered AI execution across low-end (<3 GB RAM, e.g. 2 GB) and mid-range (3–6 GB RAM) Android devices (quantised on-device speech/intent on ≥3 GB with cloud/recorded-audio fallbacks on 2 GB).

## 5. MVP modules (see SCOPE.md for boundaries)
M1 Multi-profile and multilingual onboarding · M2 Offline sync and outbox engine · M3 Panchayat hub and notice board · M4 Grievance redressal · M5 Grounded voice and scheme RAG · M6 Field mode and Panchayat web console.

## 6. Functional requirements
Identified as `FR-<module>.<n>`; each maps to user stories in `USER_STORIES.md`.

**M1** FR-1.1 language selection first · FR-1.2 lightweight registration (no mandatory Aadhaar) · FR-1.3 multi-user PIN profile switching · FR-1.4 guest mode and Sahayak assisted mode · FR-1.5 voice/visual consent capture · FR-1.6 local font subsetting.
**M2** FR-2.1 local-first caching of notices, directory, schemes · FR-2.2 append-only outbox for offline grievances/inspections · FR-2.3 delta sync with WorkManager and exponential backoff · FR-2.4 UUIDv7 idempotency keys · FR-2.5 compressed media upload · FR-2.6 clear sync badges and freshness timestamps.
**M3** FR-3.1 representative directory · FR-3.2 citizen charter · FR-3.3 public works status · FR-3.4 categorised text + audio notices (official upload or server-generated TTS) with automatic expiry · FR-3.5 client TTS playback fallback · FR-3.6 role-based publishing via web admin · FR-3.7 read-only IMD weather, Agmarknet mandi price adapters, and official government portal deep-links.
**M4** FR-4.1 voice/text/photo/location complaint submission · FR-4.2 automatic department categorisation · FR-4.3 duplicate detection (cosine similarity) · FR-4.4 tracking timeline · FR-4.5 official assignment · FR-4.6 citizen reopen and feedback loop.
**M5** FR-5.1 push-to-talk local-language assistant · FR-5.2 scheme discovery and document checklists · FR-5.3 one pilot sector: water and sanitation (`D-001`) · FR-5.4 source citations and verification timestamps · FR-5.5 escalation to human officials/helplines when ungrounded.
**M6** FR-6.1 mobile field-worker task view · FR-6.2 offline inspection evidence capture · FR-6.3 web dashboard for grievances, notices and analytics · FR-6.4 RBAC, OAuth2/JWT auth · FR-6.5 multi-tenant Gram Panchayat data model.

## 7. Non-functional requirements
- **Offline reliability:** 100% of core browsing and grievance-drafting flows work in airplane mode; >99.5% eventual sync reconciliation accuracy; zero duplicate records.
- **Performance:** base APK <30 MB; cold start <3 s on entry-level Android; stable memory/battery during voice and camera capture; no continuous background GPS/mic polling.
- **AI quality:** ≥90% intent classification accuracy on test complaint data; ≥95% factual faithfulness on the golden scheme/advisory Q&A benchmark.
- **Usability:** high task-completion and low error rates for first-time and low-literacy users versus traditional text forms.
- **Privacy/regulatory:** DPDP Act 2023 alignment; data minimisation (no DOB/age collection, no behavioural profiling or ad SDKs to enforce strict exclusion of child behavioural profiling); encrypted local storage; granular consent logs.
- **Security:** TLS, RBAC, tenant isolation, audit logging, containerised deployment.
- **Availability of core workflows without AI:** deterministic rule-based routing remains functional if AI inference is offline.

## 8. Success metrics
See `docs/testing/TEST_STRATEGY.md` (four benchmarks: offline reliability, device performance, AI grounding/routing accuracy, usability/accessibility).

## 9. Out of scope
Everything in `SCOPE.md` "Deferred (M7)".

## 10. Sustainability and viability (context)
Essential civic access stays free for citizens (no ads, no personal-data monetisation). At scale, costs are sustained via Gram Panchayat/state e-governance SaaS contracts, CSR rural-development grants and FPO/institutional partnerships.

## 11. Assumptions and open questions
Tracked in `docs/agent/DECISIONS_PENDING.md` (pilot sector choice, languages for MVP, hosting, Google Gemini free-tier speech/LLM config, device test matrix).
