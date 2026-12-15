package com.gramsetu.core.domain.model

/**
 * Canonical RBAC roles aligned with ADR-0008 and backend `app/auth/roles.py`.
 */
enum class UserRole(val wireValue: String) {
    GUEST("guest"),
    RESIDENT("resident"),
    SAHAYAK("sahayak"),
    FIELD_WORKER("field_worker"),
    OFFICIAL("official"),
    VERIFIER("verifier"),
    ADMIN("admin"),
    ;

    companion object {
        fun fromWireValue(value: String): UserRole {
            return entries.firstOrNull {
                it.wireValue.equals(value, ignoreCase = true)
            } ?: RESIDENT
        }
    }
}
