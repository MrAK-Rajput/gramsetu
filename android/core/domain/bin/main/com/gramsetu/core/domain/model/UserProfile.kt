package com.gramsetu.core.domain.model

/**
 * Local household member profile stored in encrypted Room (no Aadhaar in MVP).
 */
data class UserProfile(
    val id: String,
    val tenantId: String,
    val username: String,
    val displayName: String,
    val language: LanguageCode,
    val ward: String?,
    val role: UserRole,
    val failedPinAttempts: Int,
    val lockedUntilEpochMs: Long?,
    val isActiveSession: Boolean,
    val createdAtEpochMs: Long,
    val tenantName: String = "",
    val isServerLinked: Boolean = false,
)
