# Monitoring
Health endpoints `/healthz`, `/readyz`; structured logs without PII; metrics: API latency/errors, sync success rate, outbox backlog age (client-reported, batched on Wi-Fi), classifier fallback rate, RAG refusal/escalation rate, ASR errors, storage usage. Alerts for elevated 5xx, failing sync, AI service down.

On Render Free, also inspect service sleep/cold-start time, memory restarts, monthly instance-hours, outbound bandwidth, and build minutes. On Supabase Free, inspect database/file-storage size and egress, and whether inactivity has paused the project. Health checks are liveness/readiness signals, not an uptime guarantee; avoid synthetic polling to defeat provider sleep.
