# Privacy and Data (DPDP Act 2023 alignment)
Not legal advice; have the project's faculty/legal contact review before any real deployment.
## Principles
Data minimisation; purpose limitation; explicit granular consent logs; no mandatory Aadhaar for public information; no child behavioural profiling; no ads or personal-data monetisation; encrypted local storage; secure transport; audit logging.
## Data inventory (to maintain)
| Data | Purpose | Where stored | Retention (proposed) | Access |
|---|---|---|---|---|
| Display name, language, ward | Service personalisation, routing | Device + server | Account lifetime | Owner, tenant officials as needed |
| Phone (optional) | Notifications/contact | Server | Until deletion | Minimal roles |
| Grievance text/voice/photo/location | Redressal | Server + object storage | Per Panchayat policy | Assigned officials |
| Consent records | Compliance | Server | Retain per policy | Admins/auditors |
| Voice audio for ASR | Transcription | Transient; not used for training | Delete after processing unless part of a grievance | Service only |
## Rights and processes (to implement)
Access, correction, deletion requests; consent withdrawal; grievance officer contact; breach response (see `docs/ops/INCIDENT_RUNBOOK.md`).
## Rules for agents
No real citizen data in repo, tests or prompts; use synthetic seed data in `data/seed/`.
