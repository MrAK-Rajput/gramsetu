"""Authentication and profile endpoints (`/auth/*`, `/me`)."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Request, status

from app.auth.dependencies import get_current_auth, require_roles
from app.auth.roles import AUTHENTICATED_ROLES
from app.auth.schemas import (
    AccountErasureResponse,
    AuthContext,
    ConsentWithdrawalRequest,
    ConsentWithdrawalResponse,
    GuestTokenRequest,
    LoginRequest,
    MeResponse,
    MeUpdateRequest,
    RefreshRequest,
    RegisterRequest,
    TokenResponse,
)
from app.core.rate_limit import enforce_auth_rate_limit
from app.services.auth_service import AuthService

router = APIRouter(tags=["auth"])


def get_auth_service(request: Request) -> AuthService:
    """Resolve the AuthService wired on FastAPI application state."""
    return AuthService(
        tenant_repo=request.app.state.tenant_repo,
        user_repo=request.app.state.user_repo,
        settings=request.app.state.settings,
        storage_service=getattr(request.app.state, "storage_service", None),
    )


@router.post("/auth/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
async def register(
    payload: RegisterRequest,
    service: Annotated[AuthService, Depends(get_auth_service)],
    _rate_limit: Annotated[None, Depends(enforce_auth_rate_limit)],
) -> TokenResponse:
    """Register a resident with username + PIN (no mandatory Aadhaar)."""
    return await service.register_resident(payload)


@router.post("/auth/login", response_model=TokenResponse, status_code=status.HTTP_200_OK)
async def login(
    payload: LoginRequest,
    service: Annotated[AuthService, Depends(get_auth_service)],
    _rate_limit: Annotated[None, Depends(enforce_auth_rate_limit)],
) -> TokenResponse:
    """Authenticate an existing resident/staff user with username + PIN."""
    return await service.login(payload)


@router.post("/auth/refresh", response_model=TokenResponse, status_code=status.HTTP_200_OK)
async def refresh(
    payload: RefreshRequest,
    service: Annotated[AuthService, Depends(get_auth_service)],
) -> TokenResponse:
    """Rotate a refresh JWT into a fresh access/refresh token pair."""
    return await service.refresh(payload.refresh_token)


@router.post("/auth/guest", response_model=TokenResponse, status_code=status.HTTP_200_OK)
async def guest_session(
    payload: GuestTokenRequest,
    service: Annotated[AuthService, Depends(get_auth_service)],
    _rate_limit: Annotated[None, Depends(enforce_auth_rate_limit)],
) -> TokenResponse:
    """Issue a browse-only tenant-scoped token for unregistered Guest mode."""
    return await service.issue_guest_token(payload.tenant_id)


@router.get("/me", response_model=MeResponse, status_code=status.HTTP_200_OK)
async def read_me(
    auth: Annotated[AuthContext, Depends(require_roles(*AUTHENTICATED_ROLES))],
    service: Annotated[AuthService, Depends(get_auth_service)],
) -> MeResponse:
    """Return the authenticated non-guest user's profile."""
    return await service.get_me(auth)


@router.patch("/me", response_model=MeResponse, status_code=status.HTTP_200_OK)
async def update_me(
    payload: MeUpdateRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*AUTHENTICATED_ROLES))],
    service: Annotated[AuthService, Depends(get_auth_service)],
) -> MeResponse:
    """Update allowed profile fields for the authenticated non-guest user."""
    _ = get_current_auth  # referenced by require_roles dependency
    return await service.update_me(auth, payload)


@router.delete("/me", response_model=AccountErasureResponse, status_code=status.HTTP_200_OK)
async def erase_me(
    auth: Annotated[AuthContext, Depends(require_roles(*AUTHENTICATED_ROLES))],
    service: Annotated[AuthService, Depends(get_auth_service)],
) -> AccountErasureResponse:
    """Erase caller PII and deactivate credentials per DPDP Act 2023."""
    return await service.erase_me(auth)


@router.post(
    "/consent/{consent_id}/withdraw",
    response_model=ConsentWithdrawalResponse,
    status_code=status.HTTP_201_CREATED,
)
async def withdraw_consent(
    consent_id: UUID,
    auth: Annotated[AuthContext, Depends(require_roles(*AUTHENTICATED_ROLES))],
    service: Annotated[AuthService, Depends(get_auth_service)],
    payload: ConsentWithdrawalRequest | None = None,
) -> ConsentWithdrawalResponse:
    """Withdraw a previously captured consent record with an audit trail."""
    return await service.withdraw_consent(
        auth=auth,
        consent_id=consent_id,
        reason=payload.reason if payload is not None else None,
    )
