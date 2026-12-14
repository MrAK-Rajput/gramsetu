"""FastAPI auth, RBAC, and tenant isolation dependencies."""

from collections.abc import Callable
from typing import Annotated
from uuid import UUID

from fastapi import Depends, Request, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.auth.roles import Role
from app.auth.schemas import AuthContext
from app.auth.security import decode_token
from app.core.config import Settings
from app.core.errors import ProblemDetailError
from app.repositories.auth_repo import AuthUserRepository

_BEARER_SCHEME = HTTPBearer(auto_error=False)


def get_request_settings(request: Request) -> Settings:
    """Resolve app settings stored on FastAPI state."""
    settings: Settings = request.app.state.settings
    return settings


async def get_current_auth(
    request: Request,
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(_BEARER_SCHEME)],
    settings: Annotated[Settings, Depends(get_request_settings)],
) -> AuthContext:
    """Validate the Bearer JWT, active account status, and tenant-scoped AuthContext."""
    if credentials is None or not credentials.credentials:
        raise ProblemDetailError(
            status_code=status.HTTP_401_UNAUTHORIZED,
            title="Unauthorized",
            detail="Missing bearer authentication token.",
            error_type="https://gramsetu.local/problems/missing-token",
        )

    payload = decode_token(
        credentials.credentials,
        expected_type="access",
        secret=settings.jwt_secret,
        algorithm=settings.jwt_algorithm,
    )

    try:
        tenant_id = UUID(str(payload["tenant_id"]))
        role = Role(str(payload["role"]))
    except (ValueError, KeyError) as exc:
        raise ProblemDetailError(
            status_code=status.HTTP_401_UNAUTHORIZED,
            title="Unauthorized",
            detail="Malformed tenant or role claim in token.",
            error_type="https://gramsetu.local/problems/invalid-token-claims",
        ) from exc

    sub = str(payload["sub"])
    is_guest = role == Role.GUEST
    user_id: UUID | None = None
    if not is_guest:
        try:
            user_id = UUID(sub)
        except ValueError as exc:
            raise ProblemDetailError(
                status_code=status.HTTP_401_UNAUTHORIZED,
                title="Unauthorized",
                detail="Malformed user subject in token.",
                error_type="https://gramsetu.local/problems/invalid-token-claims",
            ) from exc

        user_repo: AuthUserRepository | None = getattr(request.app.state, "user_repo", None)
        if user_repo is not None:
            account = await user_repo.get_by_id(tenant_id, user_id)
            if account is None or account.status != "active":
                raise ProblemDetailError(
                    status_code=status.HTTP_401_UNAUTHORIZED,
                    title="Unauthorized",
                    detail="User account is inactive or erased.",
                    error_type="https://gramsetu.local/problems/inactive-user",
                    error_code="INACTIVE_USER",
                )

    username_raw = payload.get("username")
    username = str(username_raw) if isinstance(username_raw, str) else None
    return AuthContext(
        user_id=user_id,
        tenant_id=tenant_id,
        role=role,
        username=username,
        is_guest=is_guest,
    )


def require_roles(*allowed_roles: Role) -> Callable[..., AuthContext]:
    """Build a dependency enforcing that the caller holds one of the allowed roles."""
    allowed_set = frozenset(allowed_roles)

    def _check_role(
        auth: Annotated[AuthContext, Depends(get_current_auth)],
    ) -> AuthContext:
        if auth.role not in allowed_set:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="You do not have permission to perform this action.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        return auth

    return _check_role


def require_tenant_access(resource_tenant_id: UUID, auth: AuthContext) -> None:
    """Enforce strict Gram Panchayat tenant isolation on a loaded or targeted resource."""
    if resource_tenant_id != auth.tenant_id:
        raise ProblemDetailError(
            status_code=status.HTTP_403_FORBIDDEN,
            title="Forbidden",
            detail="Cross-tenant access is denied.",
            error_type="https://gramsetu.local/problems/cross-tenant-denied",
        )
