# Test Plan (traceability)
Maps requirements to tests. Fill the "Test IDs" column as tests are written.

| User story | Key scenarios | Level | Test IDs |
|---|---|---|---|
| US-1.1–1.5 | Language-first; PIN switch; wrong PIN backoff; assisted consent log | unit/UI | `backend/tests/{test_auth_rbac,test_dpdp_and_media_ttl}.py`; `android` (`DataStoreOnboardingRepositoryTest`, `LanguageOnboardingScreenTest`, `ProfileDaoAndRepoTest`, `ProfileSwitcherScreenTest`, `RoomMigrationAndConsentTest`, `GuestAndSahayakUiTest`, `KeystoreSecurityTest`) |
| US-2.1 | Browse cached content in airplane mode | unit/integration/UI | `backend/tests/test_delta_sync.py`; `android` (`FreshnessFormatterTest`, `Migration3To4Test`, `Migration6To7Test`, `RoomDeltaSyncTest`, `SyncBadgesAndFreshnessUiTest`) |
| US-2.2–2.3 | Offline submit; sync once; replay idempotent; kill mid-sync | unit/integration | `backend/tests/test_idempotency_and_sync.py`; `android` (`UuidV7Test`, `OutboxMigrationAndDaoTest`, `RetrofitOutboxTransportTest`, `WorkManagerOutboxSchedulerTest`) |
| US-2.4 | Media compression limits & orphaned media TTL cleanup | unit/integration | `backend/tests/{test_media_upload,test_dpdp_and_media_ttl}.py`; `android` (`AndroidMediaCompressorTest`, `MediaUploadManagerTest`) |
| US-3.1–3.5 | Notice expiry; TTS; role-based publish; directory/charter/works; weather/mandi/portal adapters | integration/unit/UI | `backend/tests/test_panchayat_hub.py`, `backend/tests/test_hub_feed_adapters.py`, `backend/tests/test_seed_data.py`; `android` (`Migration4To5Test`, `RoomHubRepositoryTest`, `PanchayatHubViewModelTest`, `PanchayatHubScreenTest`) |
| US-4.1–4.6 | Submit with read-back; classifier fallback; duplicate warning; timeline; reopen; citizen verify | integration/e2e | `backend/tests/test_grievance_api.py`, `backend/tests/test_rule_classifier.py`, `backend/tests/test_duplicate_detection.py`, `backend/tests/test_status_workflow_and_verify.py`, `backend/tests/test_ai_contract_and_pgvector.py`; `ai-service/tests/test_{health_and_auth,classify_and_embeddings}.py`; `android` (`RoomGrievanceTrackingRepositoryTest`, `GrievanceViewModelTest`, `GrievanceScreenTest`) |
| US-5.1–5.4 | Citations present; refusal on no source; golden faithfulness; PII & speech adapters; RAM tiering; assistant UI | AI eval/integration/UI | `ai-service/tests/test_{pii_and_speech,rag_pipeline,golden_eval}.py`; `backend/tests/test_assistant_{transcribe,query}.py`; `android` (`DeviceTierClassifierTest`, `TieredSpeechCoordinatorTest`, `RemoteAssistantRepositoryTest`, `AssistantViewModelTest`, `AssistantScreenTest`) |
| US-6.1–6.4 | Offline inspection; RBAC; cross-tenant denial; metrics; corpus approval | integration/e2e | `backend/tests/test_auth_rbac.py` (`test_rbac_and_cross_tenant_isolation_dependencies`), `backend/tests/{test_admin_metrics,test_scheme_corpus_workflow,test_field_inspections}.py`; `web-admin/src/test/{auth-rbac,grievance-dashboard,notices-and-corpus}.test.tsx`; `android` (`Migration5To6Test`, `RoomFieldInspectionRepositoryTest`, `FieldViewModelTest`, `FieldScreenTest`) |

## Device matrix (`D-008`)
| Device | RAM | Android | Role |
|---|---|---|---|
| Android Emulator (2 GB AVD, `hw.ramSize=2048`) | 2 GB | API 31+ | cold-start (TTID < 3 s), APK (< 30 MB), memory, cloud/recorded-audio fallback |
| Physical 4 GB device (`RMX2156`, 3.54 GiB RAM) | 4 GB | Android 12 (API 31) | on-device ASR/TTS tier, camera/voice/GPS capture, live `adb reverse` sync & cold start (`1453–1778 ms`, `154 MB` PSS; `PHYSICAL_DEVICE_TEST_RMX2156.md`) |
| Android Emulator (4–6 GB AVD) | 4–6 GB | API 33+ | UI/instrumented regression, high-tier pack tests |

## Measurement protocols
- **Cold start (< 3 s):** measured via `adb shell am start -W` / Macrobenchmark Time-to-Initial-Display (TTID) from process launch to first interactive frame on the 2 GB AVD and 4 GB physical device.
- **Usability study (`T-081`):** synthetic tasks with verbal informed consent, no real PII recorded, measuring task completion and error rate vs text form baseline — protocol & pre-study automated accessibility checks documented in `docs/testing/USABILITY_STUDY_PROTOCOL.md` (live participant sessions pending).
- **2 GB performance (`T-080`):** APK budgets (`7.62 MB` arm64 release / `17.94 MB` debug), startup/memory/battery hardening, and interactive `adb` verification commands documented in `docs/testing/PERFORMANCE_2GB_REPORT.md`.
