"""Canonical RBAC roles and role groups per ADR-0008 and API_SPEC.md."""

from enum import StrEnum


class Role(StrEnum):
    """Canonical GramSetu user roles scoped to a single Gram Panchayat tenant."""

    GUEST = "guest"
    RESIDENT = "resident"
    SAHAYAK = "sahayak"
    FIELD_WORKER = "field_worker"
    OFFICIAL = "official"
    VERIFIER = "verifier"
    ADMIN = "admin"


AUTHENTICATED_ROLES: tuple[Role, ...] = (
    Role.RESIDENT,
    Role.SAHAYAK,
    Role.FIELD_WORKER,
    Role.OFFICIAL,
    Role.VERIFIER,
    Role.ADMIN,
)

ALL_ROLES: tuple[Role, ...] = (Role.GUEST, *AUTHENTICATED_ROLES)

OFFICIAL_ROLES: tuple[Role, ...] = (Role.OFFICIAL, Role.ADMIN)
VERIFIER_ROLES: tuple[Role, ...] = (Role.VERIFIER, Role.ADMIN)
GRIEVANCE_FILER_ROLES: tuple[Role, ...] = (Role.RESIDENT, Role.SAHAYAK)
