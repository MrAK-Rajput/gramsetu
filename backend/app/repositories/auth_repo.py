"""Repository protocols and in-memory implementations for T-012 auth."""

from dataclasses import dataclass, field
from datetime import UTC, datetime
from typing import Any, Protocol
from uuid import UUID, uuid4

from app.auth.roles import Role


@dataclass
class TenantBbox:
    """Geographic bounding box for a Gram Panchayat."""

    min_lat: float
    max_lat: float
    min_lon: float
    max_lon: float


@dataclass
class TenantRecord:
    """Internal tenant representation."""

    id: UUID
    name: str
    district: str
    state: str
    languages: list[str]
    is_active: bool = True
    bbox: TenantBbox | None = None
    created_at: datetime = field(default_factory=lambda: datetime.now(UTC))


@dataclass
class UserRecord:
    """Internal user + lightweight profile representation."""

    id: UUID
    tenant_id: UUID
    username: str
    pin_hash: str
    role: Role
    display_name: str
    language: str
    ward: str | None = None
    phone: str | None = None
    status: str = "active"
    failed_pin_attempts: int = 0
    locked_until: datetime | None = None


class TenantRepository(Protocol):
    """Persistence contract for Gram Panchayat tenants."""

    async def list_active(self) -> list[TenantRecord]: ...

    async def get_by_id(self, tenant_id: UUID) -> TenantRecord | None: ...


class AuthUserRepository(Protocol):
    """Persistence contract for tenant-scoped user authentication."""

    async def get_by_username(self, tenant_id: UUID, username: str) -> UserRecord | None: ...

    async def get_by_id(self, tenant_id: UUID, user_id: UUID) -> UserRecord | None: ...

    async def create_resident(
        self,
        *,
        tenant_id: UUID,
        username: str,
        pin_hash: str,
        display_name: str,
        language: str,
        ward: str | None,
        phone: str | None,
    ) -> UserRecord: ...

    async def update_login_failure(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        failed_attempts: int,
        locked_until: datetime | None,
    ) -> None: ...

    async def reset_login_failures(self, *, tenant_id: UUID, user_id: UUID) -> None: ...

    async def update_profile(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        display_name: str | None,
        language: str | None,
        ward: str | None,
    ) -> UserRecord | None: ...

    async def erase_account(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        storage_service: Any = None,
    ) -> datetime | None: ...

    async def withdraw_consent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        is_admin: bool,
        consent_id: UUID,
        reason: str | None,
    ) -> tuple[UUID, str, datetime] | None: ...


class InMemoryTenantRepository:
    """In-memory tenant store used prior to T-013 Postgres wiring and for unit tests."""

    def __init__(self, initial_tenants: list[TenantRecord] | None = None) -> None:
        self._tenants: dict[UUID, TenantRecord] = {
            tenant.id: tenant for tenant in (initial_tenants or [])
        }

    async def list_active(self) -> list[TenantRecord]:
        return [tenant for tenant in self._tenants.values() if tenant.is_active]

    async def get_by_id(self, tenant_id: UUID) -> TenantRecord | None:
        tenant = self._tenants.get(tenant_id)
        if tenant is None or not tenant.is_active:
            return None
        return tenant


class InMemoryAuthUserRepository:
    """In-memory tenant-isolated user store used prior to T-013 Postgres wiring."""

    def __init__(self, initial_users: list[UserRecord] | None = None) -> None:
        self._users_by_id: dict[UUID, UserRecord] = {}
        self._username_index: dict[tuple[UUID, str], UUID] = {}
        for user in initial_users or []:
            self._users_by_id[user.id] = user
            self._username_index[(user.tenant_id, user.username)] = user.id

    async def get_by_username(self, tenant_id: UUID, username: str) -> UserRecord | None:
        user_id = self._username_index.get((tenant_id, username))
        if user_id is None:
            return None
        return self._users_by_id.get(user_id)

    async def get_by_id(self, tenant_id: UUID, user_id: UUID) -> UserRecord | None:
        user = self._users_by_id.get(user_id)
        if user is None or user.tenant_id != tenant_id:
            return None
        return user

    async def create_resident(
        self,
        *,
        tenant_id: UUID,
        username: str,
        pin_hash: str,
        display_name: str,
        language: str,
        ward: str | None,
        phone: str | None,
    ) -> UserRecord:
        if (tenant_id, username) in self._username_index:
            raise ValueError("Username already exists in this tenant.")
        user = UserRecord(
            id=uuid4(),
            tenant_id=tenant_id,
            username=username,
            pin_hash=pin_hash,
            role=Role.RESIDENT,
            display_name=display_name,
            language=language,
            ward=ward,
            phone=phone,
        )
        self._users_by_id[user.id] = user
        self._username_index[(tenant_id, username)] = user.id
        return user

    async def update_login_failure(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        failed_attempts: int,
        locked_until: datetime | None,
    ) -> None:
        user = await self.get_by_id(tenant_id, user_id)
        if user is not None:
            user.failed_pin_attempts = failed_attempts
            user.locked_until = locked_until

    async def reset_login_failures(self, *, tenant_id: UUID, user_id: UUID) -> None:
        user = await self.get_by_id(tenant_id, user_id)
        if user is not None:
            user.failed_pin_attempts = 0
            user.locked_until = None

    async def update_profile(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        display_name: str | None,
        language: str | None,
        ward: str | None,
    ) -> UserRecord | None:
        user = await self.get_by_id(tenant_id, user_id)
        if user is None:
            return None
        if display_name is not None:
            user.display_name = display_name
        if language is not None:
            user.language = language
        if ward is not None:
            user.ward = ward
        return user

    async def erase_account(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        storage_service: Any = None,
    ) -> datetime | None:
        _ = storage_service
        user = await self.get_by_id(tenant_id, user_id)
        if user is None or user.status == "deleted":
            return None
        self._username_index.pop((tenant_id, user.username), None)
        anonymized_name = f"deleted-{user.id.hex[:12]}"
        user.username = anonymized_name
        user.display_name = "Deleted User"
        user.ward = None
        user.phone = None
        user.pin_hash = "REVOKED"
        user.status = "deleted"
        user.failed_pin_attempts = 0
        user.locked_until = None
        self._username_index[(tenant_id, anonymized_name)] = user.id
        return datetime.now(UTC)

    async def withdraw_consent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        is_admin: bool,
        consent_id: UUID,
        reason: str | None,
    ) -> tuple[UUID, str, datetime] | None:
        _ = (tenant_id, actor_id, is_admin, consent_id, reason)
        return None
