"""In-memory sliding-window per-IP rate limiting for auth endpoints."""

import time
from collections import defaultdict, deque

from fastapi import Request, status

from app.core.errors import ProblemDetailError


class SlidingWindowRateLimiter:
    """Thread-safe asyncio single-process sliding-window rate limiter keyed by IP + route."""

    def __init__(self, *, max_requests: int = 30, window_seconds: int = 60) -> None:
        self._max_requests = max(1, max_requests)
        self._window_seconds = max(1, window_seconds)
        self._events: dict[str, deque[float]] = defaultdict(deque)

    def check(self, key: str, *, now: float | None = None) -> None:
        """Record one attempt for `key` or raise RFC 9457 429 Too Many Requests."""
        ts = now if now is not None else time.monotonic()
        cutoff = ts - float(self._window_seconds)
        bucket = self._events[key]
        while bucket and bucket[0] <= cutoff:
            bucket.popleft()
        if len(bucket) >= self._max_requests:
            raise ProblemDetailError(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                title="Too Many Requests",
                detail="Too many authentication attempts from this device. Please wait a moment.",
                error_type="https://gramsetu.local/problems/rate-limited",
                error_code="RATE_LIMITED",
            )
        bucket.append(ts)


def enforce_auth_rate_limit(request: Request) -> None:
    """FastAPI dependency enforcing per-IP sliding-window limits on auth endpoints."""
    limiter: SlidingWindowRateLimiter | None = getattr(request.app.state, "auth_rate_limiter", None)
    if limiter is None:
        return
    client_host = request.client.host if request.client is not None else "unknown"
    forwarded = request.headers.get("X-Forwarded-For", "").split(",")[0].strip()
    caller_ip = forwarded or client_host
    limiter.check(f"{caller_ip}:{request.url.path}")
