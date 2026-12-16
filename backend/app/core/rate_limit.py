"""In-memory sliding-window rate limiting for the auth endpoints.

Stdlib only, no extra dependency. State lives in this process, which is
fine for the single-instance deployment this service runs as; if it ever
scales to multiple instances, move this to a shared store (e.g. Redis)
or the effective limit multiplies by the instance count.

Attempts are keyed by (endpoint, client IP, normalized email). Including
the email means credential stuffing against one account is throttled even
when requests arrive through a shared proxy IP, and one user's failures
never lock out a different account from the same IP.

Limits are read from settings on every call so they can be tuned (or
disabled) via environment variables without code changes, and so tests
can monkeypatch them. Tests should call reset_rate_limits() between
cases; production code never does.
"""

import threading
import time
from collections import defaultdict, deque

from fastapi import HTTPException, Request, status

from app.core.config import settings

_lock = threading.Lock()
_attempts: dict[tuple[str, str, str], deque[float]] = defaultdict(deque)


def reset_rate_limits() -> None:
    """Clear all recorded attempts. For tests only."""
    with _lock:
        _attempts.clear()


def enforce_auth_rate_limit(request: Request, email: str, scope: str) -> None:
    """Record one auth attempt; raise 429 if the window is already full.

    `scope` separates the login and register buckets so hammering one
    endpoint does not consume the other's allowance.
    """
    if not settings.auth_rate_limit_enabled:
        return
    limit = settings.auth_rate_limit_attempts
    window = settings.auth_rate_limit_window_seconds
    if limit <= 0 or window <= 0:
        return

    client_ip = request.client.host if request.client else "unknown"
    key = (scope, client_ip, email.strip().lower())
    now = time.monotonic()

    with _lock:
        bucket = _attempts[key]
        cutoff = now - window
        while bucket and bucket[0] <= cutoff:
            bucket.popleft()
        if len(bucket) >= limit:
            retry_after = max(1, int(bucket[0] + window - now) + 1)
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail="Too many attempts. Try again later.",
                headers={"Retry-After": str(retry_after)},
            )
        bucket.append(now)
        # Opportunistically drop empty buckets so the dict cannot grow
        # without bound across many distinct emails/IPs over time.
        if len(_attempts) > 10000:
            for stale in [k for k, v in _attempts.items() if not v]:
                del _attempts[stale]
