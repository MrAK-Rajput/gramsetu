package com.gramsetu.core.domain.model

/**
 * Active app session mode enforcing capability boundaries per US-1.4 and US-1.5.
 */
sealed interface SessionMode {
    val tenantId: String
    val canBrowseHub: Boolean
    val canFileGrievance: Boolean
    val canUploadMedia: Boolean

    data class Guest(
        override val tenantId: String,
        val tenantName: String,
    ) : SessionMode {
        override val canBrowseHub: Boolean = true
        override val canFileGrievance: Boolean = false
        override val canUploadMedia: Boolean = false
    }

    data class Resident(
        val profile: UserProfile,
    ) : SessionMode {
        override val tenantId: String = profile.tenantId
        override val canBrowseHub: Boolean = true
        override val canFileGrievance: Boolean = true
        override val canUploadMedia: Boolean = true
    }

    data class SahayakAssisted(
        val operatorProfile: UserProfile,
        val beneficiaryId: String,
        val beneficiaryName: String,
        val consentLogId: String,
    ) : SessionMode {
        override val tenantId: String = operatorProfile.tenantId
        override val canBrowseHub: Boolean = true
        override val canFileGrievance: Boolean = true
        override val canUploadMedia: Boolean = true
    }
}
