# User stories and acceptance criteria

Format: `US-<module>.<n>` — acceptance criteria (AC) are the basis for tests. IDs referenced by `TASKS.md`.

## M1 Onboarding & profiles
- **US-1.1** As a resident, I pick my language before anything else. AC: first screen is language selection with icon + audio; choice persists; all strings localised.
- **US-1.2** As a resident, I register without Aadhaar. AC: only minimal fields required (username + PIN; phone optional, no SMS OTP in MVP); no Aadhaar field in MVP.
- **US-1.3** As a household member on a shared phone, I switch profiles with my PIN. AC: profile data isolated; wrong PIN lockout/backoff; explicit logout; neutral notification previews.
- **US-1.4** As a Sahayak, I file on behalf of someone in assisted mode. AC: assisted sessions are labelled; consent captured (voice or visual) and logged; actions attributed to operator and beneficiary.
- **US-1.5** As a guest, I browse public info without registering. AC: guest obtains a browse-only tenant-scoped session to read cached notices, schemes, directory, charter, and public works, but cannot file grievances or upload media.

## M2 Offline sync
- **US-2.1** As a resident offline, I browse cached notices, directory, schemes. AC: works in airplane mode; freshness timestamp visible.
- **US-2.2** As a resident, I draft and submit a grievance offline. AC: saved to Room + outbox atomically; badge "Saved on Device (Waiting to Sync)".
- **US-2.3** As a resident, when connectivity returns my grievance syncs once. AC: tracking ID received; badge "Server Acknowledged"; repeated submissions with same UUIDv7 key never create duplicates; retries use exponential backoff.
- **US-2.4** As a user on a budget phone, media uploads are compressed. AC: uploaded images/audio under configured size limits; large uploads deferrable to Wi-Fi.

## M3 Panchayat hub
- **US-3.1** As a resident, I see categorised notices and hear them read aloud. AC: text + audio notices (official upload or server-synthesised TTS); client TTS playback works offline when audio/TTS pack cached.
- **US-3.2** As a resident, I see expired notices disappear automatically. AC: expiry date respected on client and server.
- **US-3.3** As a resident, I view representative directory, citizen charter and public works status. AC: cached, with freshness timestamp.
- **US-3.4** As an official, I publish a notice with role-based permission. AC: only authorised roles can publish; audit-logged.
- **US-3.5** As a resident, I view cached IMD weather, Agmarknet mandi updates, and official portal deep-links. AC: adapter fetches public data into cached read-only cards with freshness timestamp and deep-links to statutory portals (`ADR-0006`).

## M4 Grievances
- **US-4.1** As a resident, I file a complaint by voice/text/photo/location. AC: read-back confirmation (audio + text) before submit; GPS optional; on 2 GB devices offline, recorded audio queues via outbox for server-side transcription upon sync.
- **US-4.2** As a system, I auto-categorise the complaint to a department. AC: classifier suggestion with deterministic rule-based fallback when AI is unavailable; ≥90% accuracy on test set.
- **US-4.3** As a resident, I am warned about likely duplicates. AC: cosine-similarity check against nearby open grievances; user can still submit.
- **US-4.4** As a resident, I track a timeline of status transitions. AC: SUBMITTED → ASSIGNED → IN_PROGRESS → RESOLVED → VERIFIED_CLOSED, plus REOPENED.
- **US-4.5** As an official, I assign a grievance to a responder. AC: assignment logged, tenant-isolated.
- **US-4.6** As a resident, I verify resolution, reopen or give feedback. AC: reopen returns ticket to active queue with reason.

## M5 Grounded voice & RAG
- **US-5.1** As a resident, I ask about a scheme by voice in my language. AC: push-to-talk with visible state; transcript shown for confirmation.
- **US-5.2** As a resident, I get eligibility checklists and required documents with sources. AC: every answer cites source + verification date.
- **US-5.3** As a resident, when the assistant lacks a verified source it refuses and escalates. AC: golden negative cases pass; shows official/helpline contact.
- **US-5.4** As a resident, I get pilot-sector advisories (water and sanitation) from verified content only. AC: ≥95% faithfulness on golden set.

## M6 Field mode & web console
- **US-6.1** As a field worker, I see assigned inspection tasks offline. AC: tasks cached; evidence (photo, GPS, notes) captured offline; syncs via outbox.
- **US-6.2** As an official, I manage grievances on a web dashboard. AC: filter/assign/close; metrics on resolution time and volume.
- **US-6.3** As an admin, I log in with JWT/OAuth2 and see only my Gram Panchayat. AC: RBAC enforced; cross-tenant access denied in tests.
- **US-6.4** As a content verifier, I approve documents before they enter the RAG corpus. AC: corpus entries carry verification metadata.
