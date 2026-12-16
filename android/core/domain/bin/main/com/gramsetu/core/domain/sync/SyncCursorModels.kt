package com.gramsetu.core.domain.sync

import com.gramsetu.core.domain.model.LanguageCode

data class FreshnessRecord(
    val tenantId: String,
    val resource: String,
    val cursor: String?,
    val lastFetchedAtEpochMs: Long?,
    val lastSyncError: String?,
)

data class CachedNotice(
    val id: String,
    val tenantId: String,
    val category: String,
    val title: String,
    val body: String,
    val audioAssetId: String?,
    val publishAtIso: String,
    val expiresAtIso: String?,
    val updatedAtIso: String,
    val fetchedAtEpochMs: Long,
    val expiresAtEpochMs: Long? = null,
    val localAudioPath: String? = null,
    val titleHi: String = "",
    val bodyHi: String = "",
) {
    fun localizedTitle(language: LanguageCode): String =
        when (language) {
            LanguageCode.HINDI -> titleHi.takeIf { it.isNotBlank() } ?: title
            LanguageCode.ENGLISH -> title
        }

    fun localizedBody(language: LanguageCode): String =
        when (language) {
            LanguageCode.HINDI -> bodyHi.takeIf { it.isNotBlank() } ?: body
            LanguageCode.ENGLISH -> body
        }
}

data class CachedScheme(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val publisher: String,
    val language: String,
    val sector: String,
    val verifiedAtIso: String?,
    val status: String,
    val updatedAtIso: String,
    val fetchedAtEpochMs: Long,
)

data class DeltaSyncOutcome(
    val resource: String,
    val appliedCount: Int,
    val tombstoneCount: Int,
    val fetchedAtEpochMs: Long?,
    val offlineFallback: Boolean,
    val errorMessage: String? = null,
)
