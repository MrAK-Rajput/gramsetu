package com.gramsetu.core.domain.sync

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
)

data class DeltaSyncOutcome(
    val resource: String,
    val appliedCount: Int,
    val tombstoneCount: Int,
    val fetchedAtEpochMs: Long?,
    val offlineFallback: Boolean,
    val errorMessage: String? = null,
)
