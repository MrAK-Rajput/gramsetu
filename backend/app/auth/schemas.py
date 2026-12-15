"""Pydantic schemas for authentication, profiles, and tenant listing."""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.auth.roles import Role


class AuthContext(BaseModel):
    """Authenticated caller context extracted from a verified JWT."""

    user_id: UUID | None
    tenant_id: UUID
    role: Role
    username: str | None = None
    is_guest: bool = False


class RegisterRequest(BaseModel):
    """Lightweight resident registration payload (no Aadhaar field in MVP)."""

    model_config = ConfigDict(extra="forbid")

    tenant_id: UUID
    username: str = Field(min_length=3, max_length=64, pattern=r"^[a-zA-Z0-9_.-]+$")
    pin: str = Field(min_length=4, max_length=6, pattern=r"^\d{4,6}$")
    display_name: str = Field(min_length=1, max_length=120)
    language: str = Field(default="hi", pattern=r"^[a-z]{2,5}$")
    ward: str | None = Field(default=None, max_length=64)
    phone: str | None = Field(default=None, max_length=20)

    @field_validator("username")
    @classmethod
    def normalize_username(cls, value: str) -> str:
        """Normalize username to lowercase for consistent lookup."""
        return value.strip().lower()


class LoginRequest(BaseModel):
    """Username + PIN login request scoped to a Gram Panchayat tenant."""

    model_config = ConfigDict(extra="forbid")

    tenant_id: UUID
    username: str = Field(min_length=3, max_length=64)
    pin: str = Field(min_length=4, max_length=6, pattern=r"^\d{4,6}$")

    @field_validator("username")
    @classmethod
    def normalize_username(cls, value: str) -> str:
        """Normalize username to lowercase."""
        return value.strip().lower()


class GuestTokenRequest(BaseModel):
    """Request for a read-only tenant-scoped Guest session token."""

    model_config = ConfigDict(extra="forbid")

    tenant_id: UUID


class RefreshRequest(BaseModel):
    """Refresh token rotation request."""

    model_config = ConfigDict(extra="forbid")

    refresh_token: str = Field(min_length=16)


class TokenResponse(BaseModel):
    """OAuth2-compatible JWT bearer token pair response."""

    access_token: str
    refresh_token: str | None = None
    token_type: Literal["bearer"] = "bearer"
    expires_in: int
    role: Role
    tenant_id: UUID


class MeResponse(BaseModel):
    """Current authenticated user profile."""

    user_id: UUID
    tenant_id: UUID
    username: str
    display_name: str
    language: str
    ward: str | None
    role: Role
    status: str


class MeUpdateRequest(BaseModel):
    """Allowed self-service profile updates."""

    model_config = ConfigDict(extra="forbid")

    display_name: str | None = Field(default=None, min_length=1, max_length=120)
    language: str | None = Field(default=None, pattern=r"^[a-z]{2,5}$")
    ward: str | None = Field(default=None, max_length=64)


class TenantBoundingBox(BaseModel):
    """Geographic bounding box enclosing the Gram Panchayat boundary."""

    min_lat: float
    max_lat: float
    min_lon: float
    max_lon: float


class TenantSummary(BaseModel):
    """Public Gram Panchayat metadata for onboarding tenant selection."""

    id: UUID
    name: str
    district: str
    state: str
    languages: list[str]
    bbox: TenantBoundingBox | None = None
    created_at: datetime | None = None


class AccountErasureResponse(BaseModel):
    """Confirmation of DPDP self-service account erasure and PII anonymization."""

    user_id: UUID
    tenant_id: UUID
    status: Literal["deleted"]
    erased_at: datetime


class ConsentWithdrawalRequest(BaseModel):
    """Optional caller reason when withdrawing prior DPDP consent."""

    model_config = ConfigDict(extra="forbid")

    reason: str | None = Field(default=None, max_length=500)


class ConsentWithdrawalResponse(BaseModel):
    """Confirmation of DPDP consent withdrawal with audit linkage."""

    consent_id: UUID
    withdrawal_log_id: UUID
    tenant_id: UUID
    original_purpose: str
    status: Literal["withdrawn"]
    withdrawn_at: datetime
