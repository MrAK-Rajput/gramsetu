"""Authentication and profile business logic."""

from datetime import UTC, datetime, timedelta
from typing import Any
from uuid import UUID

from fastapi import status

from app.auth.roles import Role
from app.auth.schemas import (
    AccountErasureResponse,
    AuthContext,
    ConsentWithdrawalResponse,
    LoginRequest,
    MeResponse,
    MeUpdateRequest,
    RegisterRequest,
    TokenResponse,
)
from app.auth.security import (
    create_access_token,
    create_refresh_token,
    decode_token,
    hash_pin,
    verify_pin,
)
from app.core.config import Settings
from app.core.errors import ProblemDetailError
from app.repositories.auth_repo import AuthUserRepository, TenantRepository, UserRecord


class AuthService:
    """Coordinates tenant-scoped registration, PIN login, guest tokens, and profile access."""

    def __init__(
        self,
        *,
        tenant_repo: TenantRepository,
        user_repo: AuthUserRepository,
        settings: Settings,
        storage_service: Any = None,
    ) -> None:
        self._tenants = tenant_repo
        self._users = user_repo
        self._settings = settings
        self._storage = storage_service

    async def _require_active_tenant(self, tenant_id: UUID) -> None:
        tenant = await self._tenants.get_by_id(tenant_id)
        if tenant is None:
            raise ProblemDetailError(
                status_code=status.HTTP_404_NOT_FOUND,
                title="Not Found",
                detail="Gram Panchayat tenant not found.",
                error_type="https://gramsetu.local/problems/tenant-not-found",
            )

    def _build_token_pair(self, user: UserRecord) -> TokenResponse:
        access_token = create_access_token(
            user_id=user.id,
            tenant_id=user.tenant_id,
            role=user.role,
            username=user.username,
            ttl_minutes=self._settings.jwt_access_ttl_min,
            secret=self._settings.jwt_secret,
            algorithm=self._settings.jwt_algorithm,
        )
        refresh_token = create_refresh_token(
            user_id=user.id,
            tenant_id=user.tenant_id,
            role=user.role,
            username=user.username,
            ttl_days=self._settings.jwt_refresh_ttl_days,
            secret=self._settings.jwt_secret,
            algorithm=self._settings.jwt_algorithm,
        )
        return TokenResponse(
            access_token=access_token,
            refresh_token=refresh_token,
            expires_in=self._settings.jwt_access_ttl_min * 60,
            role=user.role,
            tenant_id=user.tenant_id,
        )

    async def register_resident(self, payload: RegisterRequest) -> TokenResponse:
        """Register a resident with username + PIN (always forced to `resident` role)."""
        await self._require_active_tenant(payload.tenant_id)
        existing = await self._users.get_by_username(payload.tenant_id, payload.username)
        if existing is not None:
            raise ProblemDetailError(
                status_code=status.HTTP_409_CONFLICT,
                title="Conflict",
                detail="Username already exists in this Gram Panchayat.",
                error_type="https://gramsetu.local/problems/username-exists",
            )

        user = await self._users.create_resident(
            tenant_id=payload.tenant_id,
            username=payload.username,
            pin_hash=hash_pin(payload.pin),
            display_name=payload.display_name,
            language=payload.language,
            ward=payload.ward,
            phone=payload.phone,
        )
        return self._build_token_pair(user)

    async def login(self, payload: LoginRequest) -> TokenResponse:
        """Authenticate a user via tenant + username + PIN with lockout protection."""
        await self._require_active_tenant(payload.tenant_id)
        user = await self._users.get_by_username(payload.tenant_id, payload.username)
        if user is None or user.status != "active":
            raise ProblemDetailError(
                status_code=status.HTTP_401_UNAUTHORIZED,
                title="Unauthorized",
                detail="Invalid credentials.",
                error_type="https://gramsetu.local/problems/invalid-credentials",
            )

        now = datetime.now(UTC)
        if user.locked_until is not None and user.locked_until > now:
            raise ProblemDetailError(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                title="Too Many Requests",
                detail="Account temporarily locked due to repeated invalid PIN attempts.",
                error_type="https://gramsetu.local/problems/pin-locked",
            )

        if not verify_pin(payload.pin, user.pin_hash):
            attempts = user.failed_pin_attempts + 1
            locked_until = None
            if attempts >= self._settings.pin_max_failed_attempts:
                locked_until = now + timedelta(seconds=self._settings.pin_lockout_seconds)
            await self._users.update_login_failure(
                tenant_id=user.tenant_id,
                user_id=user.id,
                failed_attempts=attempts,
                locked_until=locked_until,
            )
            if locked_until is not None:
                raise ProblemDetailError(
                    status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                    title="Too Many Requests",
                    detail="Too many failed PIN attempts. Please try again later.",
                    error_type="https://gramsetu.local/problems/pin-locked",
                )
            raise ProblemDetailError(
                status_code=status.HTTP_401_UNAUTHORIZED,
                title="Unauthorized",
                detail="Invalid credentials.",
                error_type="https://gramsetu.local/problems/invalid-credentials",
            )

        if user.failed_pin_attempts > 0 or user.locked_until is not None:
            await self._users.reset_login_failures(tenant_id=user.tenant_id, user_id=user.id)

        return self._build_token_pair(user)

    async def refresh(self, refresh_token: str) -> TokenResponse:
        """Rotate a valid refresh token for an active user."""
        payload = decode_token(
            refresh_token,
            expected_type="refresh",
            secret=self._settings.jwt_secret,
            algorithm=self._settings.jwt_algorithm,
        )
        try:
            tenant_id = UUID(str(payload["tenant_id"]))
            user_id = UUID(str(payload["sub"]))
        except (ValueError, KeyError) as exc:
            raise ProblemDetailError(
                status_code=status.HTTP_401_UNAUTHORIZED,
                title="Unauthorized",
                detail="Invalid refresh token claims.",
                error_type="https://gramsetu.local/problems/invalid-token-claims",
            ) from exc

        user = await self._users.get_by_id(tenant_id, user_id)
        if user is None or user.status != "active":
            raise ProblemDetailError(
                status_code=status.HTTP_401_UNAUTHORIZED,
                title="Unauthorized",
                detail="User account is no longer active.",
                error_type="https://gramsetu.local/problems/inactive-user",
            )
        return self._build_token_pair(user)

    async def issue_guest_token(self, tenant_id: UUID) -> TokenResponse:
        """Issue a browse-only tenant-scoped token for unregistered Guest sessions."""
        await self._require_active_tenant(tenant_id)
        access_token = create_access_token(
            user_id=None,
            tenant_id=tenant_id,
            role=Role.GUEST,
            username=None,
            ttl_minutes=self._settings.jwt_guest_ttl_min,
            secret=self._settings.jwt_secret,
            algorithm=self._settings.jwt_algorithm,
        )
        return TokenResponse(
            access_token=access_token,
            refresh_token=None,
            expires_in=self._settings.jwt_guest_ttl_min * 60,
            role=Role.GUEST,
            tenant_id=tenant_id,
        )

    async def get_me(self, auth: AuthContext) -> MeResponse:
        """Return the authenticated non-guest user's profile."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Guest sessions do not have a user profile.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        user = await self._users.get_by_id(auth.tenant_id, auth.user_id)
        if user is None or user.status != "active":
            raise ProblemDetailError(
                status_code=status.HTTP_401_UNAUTHORIZED,
                title="Unauthorized",
                detail="User account is no longer active.",
                error_type="https://gramsetu.local/problems/inactive-user",
            )
        return MeResponse(
            user_id=user.id,
            tenant_id=user.tenant_id,
            username=user.username,
            display_name=user.display_name,
            language=user.language,
            ward=user.ward,
            role=user.role,
            status=user.status,
        )

    async def update_me(self, auth: AuthContext, payload: MeUpdateRequest) -> MeResponse:
        """Update allowed profile fields for the authenticated non-guest user."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Guest sessions cannot modify a profile.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        user = await self._users.update_profile(
            tenant_id=auth.tenant_id,
            user_id=auth.user_id,
            display_name=payload.display_name,
            language=payload.language,
            ward=payload.ward,
        )
        if user is None or user.status != "active":
            raise ProblemDetailError(
                status_code=status.HTTP_401_UNAUTHORIZED,
                title="Unauthorized",
                detail="User account is no longer active.",
                error_type="https://gramsetu.local/problems/inactive-user",
            )
        return MeResponse(
            user_id=user.id,
            tenant_id=user.tenant_id,
            username=user.username,
            display_name=user.display_name,
            language=user.language,
            ward=user.ward,
            role=user.role,
            status=user.status,
        )

    async def erase_me(self, auth: AuthContext) -> AccountErasureResponse:
        """Anonymize the authenticated caller's PII and deactivate their credentials."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Guest sessions cannot request account erasure.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        erased_at = await self._users.erase_account(
            tenant_id=auth.tenant_id,
            user_id=auth.user_id,
            storage_service=self._storage,
        )
        if erased_at is None:
            raise ProblemDetailError(
                status_code=status.HTTP_404_NOT_FOUND,
                title="Not Found",
                detail="Active account not found.",
                error_type="https://gramsetu.local/problems/user-not-found",
            )
        return AccountErasureResponse(
            user_id=auth.user_id,
            tenant_id=auth.tenant_id,
            status="deleted",
            erased_at=erased_at,
        )

    async def withdraw_consent(
        self,
        *,
        auth: AuthContext,
        consent_id: UUID,
        reason: str | None,
    ) -> ConsentWithdrawalResponse:
        """Withdraw prior DPDP consent for the authenticated owner or tenant admin."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Authenticated user session required to withdraw consent.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        outcome = await self._users.withdraw_consent(
            tenant_id=auth.tenant_id,
            actor_id=auth.user_id,
            is_admin=auth.role == Role.ADMIN,
            consent_id=consent_id,
            reason=reason,
        )
        if outcome is None:
            raise ProblemDetailError(
                status_code=status.HTTP_404_NOT_FOUND,
                title="Not Found",
                detail="Consent record not found in this Gram Panchayat.",
                error_type="https://gramsetu.local/problems/consent-not-found",
            )
        withdrawal_log_id, original_purpose, withdrawn_at = outcome
        return ConsentWithdrawalResponse(
            consent_id=consent_id,
            withdrawal_log_id=withdrawal_log_id,
            tenant_id=auth.tenant_id,
            original_purpose=original_purpose,
            status="withdrawn",
            withdrawn_at=withdrawn_at,
        )
