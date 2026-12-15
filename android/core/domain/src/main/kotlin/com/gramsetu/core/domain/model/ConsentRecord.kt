package com.gramsetu.core.domain.model

enum class ConsentMode(val wireValue: String) {
    VOICE("voice"),
    VISUAL("visual"),
    TEXT("text"),
    ;

    companion object {
        fun fromWireValue(value: String): ConsentMode {
            return entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: VISUAL
        }
    }
}

/**
 * Granular consent record stored locally in Room (`consent_local`) prior to outbox sync.
 */
data class ConsentRecord(
    val id: String,
    val tenantId: String,
    val userId: String?,
    val beneficiaryId: String,
    val beneficiaryName: String,
    val operatorId: String?,
    val purpose: String,
    val mode: ConsentMode,
    val consentGranted: Boolean,
    val syncStatus: SyncStatus,
    val createdAtEpochMs: Long,
    val serverConsentId: String? = null,
    val withdrawnAtEpochMs: Long? = null,
)
