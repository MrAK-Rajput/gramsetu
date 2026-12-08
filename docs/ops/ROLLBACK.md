# Rollback
Backend: redeploy previous container tag; database migrations must be backward compatible for one release (expand/contract). AI service: roll back model/prompt config independently; system must keep working via rule-based fallback. Android: staged rollout; keep server APIs backward compatible with older app versions (offline queues may hold old-format payloads).
