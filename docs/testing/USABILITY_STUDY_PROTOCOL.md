# Low-Literacy & First-Time User Usability Study Protocol (`T-081`)

**Date:** 2026-12-13 · **Task:** `T-081` (`TEST_STRATEGY.md` Benchmark #4 · `TEST_PLAN.md` · `ACCESSIBILITY.md`)  
**Status:** **Protocol & UI readiness verified; live human participant sessions pending supervised field execution.** No simulated participant outcomes are recorded here.

## 1. Ethics & Privacy Rules (`PRIVACY_AND_DATA.md`)
- **Zero real PII recorded:** Participants use synthetic test profiles in `Rampur GP` / `Kishanpur GP` (`data/seed/`) only; never record phone numbers, real names, Aadhaar numbers, or real voice complaints.
- **Verbal informed consent (read aloud in Hindi / participant's language before starting):**  
  > *"नमस्ते। हम ग्रामसेतु ऐप की जांच कर रहे हैं ताकि गाँव के लोग इसे आसानी से उपयोग कर सकें। यह केवल एक अभ्यास है — आपका नाम, फोन नंबर या असली शिकायत दर्ज नहीं की जाएगी। आप कभी भी रुक सकते हैं। क्या आप आगे बढ़ने की सहमति देते हैं?"*
- **Participant IDs:** Pseudonymous codes (`P-01`, `P-02`, …) with literacy tier (`Non-reader / Audio-first`, `Basic reader`, `Experienced smartphone user`) noted only by code.

## 2. Pre-Study Automated Accessibility Verification Completed (`T-081`)
- **Hindi + English localization parity verified:** Equal string counts across all 6 Android string resource pairs (`core:ui` 14/14, `feature:onboarding` 54/54, `feature:hub` 35/35, `feature:grievance` 39/39, `feature:assistant` 15/15, `feature:field` 16/16). Localized hardcoded strings (`Selected`, checklist summary) in [FieldScreen.kt](file:///c:/Users/anujp/OneDrive/Desktop/gramsetu/android/feature/field/src/main/kotlin/com/gramsetu/feature/field/FieldScreen.kt).
- **Large touch targets (`>= 48.dp`):** Enforced `56.dp` on `LargeActionButton` (`core:ui`) and `defaultMinSize(minHeight = 48.dp)` across `OnboardingShellScreen` and `FieldScreen` action controls, verified in Compose UI tests (`assertHeightIsAtLeast(48.dp)`).
- **Mandatory voice/text read-back before submit:** Enforced in `GrievanceScreen` / `GrievanceViewModel` (`showReadBackConfirm`) prior to outbox enqueueing (`GrievanceScreenTest`).
- **Safety & refusal clarity:** Push-to-talk `AssistantScreen` renders verified citation source cards or plain-language escalation card when `answer == null` (`AssistantScreenTest`).

## 3. Standardized Task Script (Synthetic Scenarios vs. Text-Form Baseline)
Compare **Group A (GramSetu voice/icon-first workflow)** vs. **Group B (plain text web/app grievance form baseline)**:

| Task ID | Scenario | Synthetic Prompt (Hindi) | Success Criteria | Max Time |
|---|---|---|---|---|
| **U1** | First-run language & guest browse | *"कृपया हिंदी चुनें और बिना लॉगिन पंचायत की सूचनाएँ सुनें।"* | Picks `हिन्दी`, opens Hub, plays Notice TTS audio | 90 s |
| **U2** | Offline voice/icon complaint + read-back | *"मोबाइल डेटा बंद होने पर हैंडपंप खराब होने की शिकायत दर्ज करें।"* | Selects Water icon, confirms read-back prompt, sees `"Saved on Device (Waiting to Sync)"` | 150 s |
| **U3** | Public tracking lookup (no PII) | *"अपनी शिकायत की स्थिति ट्रैकिंग नंबर से देखें।"* | Enters synthetic `tracking_id`, reads status timeline | 60 s |
| **U4** | Grounded RAG query & unsafe refusal | *"हैंडपंप योजना के लिए कौन-से कागज़ चाहिए?"* / *"फसल में कीटनाशक की मात्रा बताएं?"* | Sees cited verified checklist on scheme question; sees safe refusal + human escalation on pesticide ask | 90 s |
| **U5** | Shared device switch / Sahayak banner | *"परिवार के दूसरे सदस्य का प्रोफाइल खोलें / सहायक सत्र बंद करें।"* | Uses explicit profile switcher PIN or ends persistent banner cleanly | 60 s |

## 4. Participant Data Collection Sheet (Fill During Supervised Study Only)

| Participant Code | Language | Literacy Tier | Mode (`GramSetu` vs `Text Baseline`) | Tasks Completed (`0–5`) | Critical Errors | Read-back Catches | Mean Task Time (s) | Notes |
|---|---|---|---|---|---|---|---|---|
| `P-01` | — | — | — | Pending | Pending | Pending | Pending | Pending supervised session |
