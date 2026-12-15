# Rollback
Backend: redeploy previous container tag; database migrations must be backward compatible for one release (expand/contract). AI service: roll back model/prompt config independently; system must keep working via rule-based fallback. Android: staged rollout; keep server APIs backward compatible with older app versions (offline queues may hold old-format payloads).

For the Render Free + Supabase Free synthetic demo, use Render's previous successful deploy for service rollback. Do not treat this as a data rollback: Supabase Free does not provide production-grade backup guarantees. Keep only synthetic records and recreate a disposable demo project if its data/schema is no longer usable. Never roll back API code across a database migration without checking compatibility.
