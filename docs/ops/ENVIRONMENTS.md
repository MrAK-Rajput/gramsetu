# Environments
| Env | Purpose | Data | Notes |
|---|---|---|---|
| local | Development and integration tests | Synthetic seed | Docker Compose; backend tests require a local disposable DB and reject remote hosts |
| free-demo | Deployment rehearsal / academic demo | Synthetic only | Render Free + Supabase Free; URLs are stable until renamed/deleted, but services can sleep/pause and quotas apply |
| production | Pilot Panchayat (if any) | Real, consented | Not approved by the free-demo guide; requires privacy/security review, suitable paid/managed hosting, backups, support, and approvals |
