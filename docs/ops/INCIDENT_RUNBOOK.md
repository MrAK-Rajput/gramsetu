# Incident Runbook
1. Detect and classify (security/privacy, outage, data integrity, AI safety).
2. Contain: disable affected feature flag/endpoint; rotate exposed secrets.
3. Assess scope using audit logs; identify affected tenants/users.
4. Communicate to maintainers and, for personal-data breaches, follow the notification obligations under applicable law with legal guidance.
5. Fix, test, deploy; add regression test and a `LESSONS.md` entry.
6. Post-incident review within 5 working days; update `RISK_REGISTER.md`.
AI safety incident (unsafe or ungrounded advice shown): disable assistant for the affected topic, review corpus/prompt/thresholds, add negative golden case.
