"""PIN hashing (Argon2id) and JWT token issuance/verification helpers."""

from datetime import UTC, datetime, timedelta
from typing import Any, Literal
from uuid import UUID, uuid4

import jwt
from fastapi import status
from pwdlib import PasswordHash

from app.auth.roles import Role
from app.core.errors import ProblemDetailError

_PASSWORD_HASHER = PasswordHash.recommended()

TokenType = Literal["access", "refresh"]


def hash_pin(pin: str) -> str:
    """Hash a numeric PIN using Argon2id."""
    return _PASSWORD_HASHER.hash(pin)


def verify_pin(pin: str, pin_hash: str) -> bool:
    """Verify a plaintext PIN against its Argon2id hash."""
    return _PASSWORD_HASHER.verify(pin, pin_hash)


def _create_token(
    *,
    subject: str,
    tenant_id: UUID,
    role: Role,
    username: str | None,
    token_type: TokenType,
    ttl: timedelta,
    secret: str,
    algorithm: str,
) -> str:
    now = datetime.now(UTC)
    payload: dict[str, Any] = {
        "sub": subject,
        "tenant_id": str(tenant_id),
        "role": role.value,
        "token_type": token_type,
        "jti": str(uuid4()),
        "iat": int(now.timestamp()),
        "exp": int((now + ttl).timestamp()),
    }
    if username is not None:
        payload["username"] = username
    return jwt.encode(payload, secret, algorithm=algorithm)


def create_access_token(
    *,
    user_id: UUID | None,
    tenant_id: UUID,
    role: Role,
    username: str | None,
    ttl_minutes: int,
    secret: str,
    algorithm: str,
) -> str:
    """Create a short-lived JWT access token for an authenticated user or guest."""
    subject = str(user_id) if user_id is not None else f"guest:{tenant_id}"
    return _create_token(
        subject=subject,
        tenant_id=tenant_id,
        role=role,
        username=username,
        token_type="access",
        ttl=timedelta(minutes=ttl_minutes),
        secret=secret,
        algorithm=algorithm,
    )


def create_refresh_token(
    *,
    user_id: UUID,
    tenant_id: UUID,
    role: Role,
    username: str,
    ttl_days: int,
    secret: str,
    algorithm: str,
) -> str:
    """Create a refresh JWT token (not issued for guest sessions)."""
    return _create_token(
        subject=str(user_id),
        tenant_id=tenant_id,
        role=role,
        username=username,
        token_type="refresh",
        ttl=timedelta(days=ttl_days),
        secret=secret,
        algorithm=algorithm,
    )


def decode_token(
    token: str,
    *,
    expected_type: TokenType,
    secret: str,
    algorithm: str,
) -> dict[str, Any]:
    """Decode and validate a JWT signature, expiry, and expected token_type."""
    try:
        payload: dict[str, Any] = jwt.decode(token, secret, algorithms=[algorithm])
    except jwt.PyJWTError as exc:
        raise ProblemDetailError(
            status_code=status.HTTP_401_UNAUTHORIZED,
            title="Unauthorized",
            detail="Invalid or expired authentication token.",
            error_type="https://gramsetu.local/problems/invalid-token",
        ) from exc

    if payload.get("token_type") != expected_type:
        raise ProblemDetailError(
            status_code=status.HTTP_401_UNAUTHORIZED,
            title="Unauthorized",
            detail="Token type is not valid for this operation.",
            error_type="https://gramsetu.local/problems/invalid-token-type",
        )

    if "tenant_id" not in payload or "role" not in payload or "sub" not in payload:
        raise ProblemDetailError(
            status_code=status.HTTP_401_UNAUTHORIZED,
            title="Unauthorized",
            detail="Authentication token is missing required claims.",
            error_type="https://gramsetu.local/problems/invalid-token-claims",
        )

    return payload
