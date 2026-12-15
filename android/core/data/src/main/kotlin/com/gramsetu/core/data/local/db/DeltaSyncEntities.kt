package com.gramsetu.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.CachedScheme
import com.gramsetu.core.domain.sync.FreshnessRecord

@Entity(
    tableName = "sync_cursor",
    primaryKeys = ["tenant_id", "resource"],
)
data class SyncCursorEntity(
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "resource")
    val resource: String,
    @ColumnInfo(name = "cursor")
    val cursor: String?,
    @ColumnInfo(name = "last_fetched_at_epoch_ms")
    val lastFetchedAtEpochMs: Long?,
    @ColumnInfo(name = "last_sync_error")
    val lastSyncError: String?,
) {
    fun toDomain(): FreshnessRecord =
        FreshnessRecord(
            tenantId = tenantId,
            resource = resource,
            cursor = cursor,
            lastFetchedAtEpochMs = lastFetchedAtEpochMs,
            lastSyncError = lastSyncError,
        )
}

@Entity(
    tableName = "cached_notice",
    indices = [
        Index(value = ["tenant_id", "tombstoned", "updated_at_iso"]),
    ],
)
data class CachedNoticeEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "category")
    val category: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "audio_asset_id")
    val audioAssetId: String?,
    @ColumnInfo(name = "publish_at_iso")
    val publishAtIso: String,
    @ColumnInfo(name = "expires_at_iso")
    val expiresAtIso: String?,
    @ColumnInfo(name = "updated_at_iso")
    val updatedAtIso: String,
    @ColumnInfo(name = "tombstoned")
    val tombstoned: Int,
    @ColumnInfo(name = "fetched_at_epoch_ms")
    val fetchedAtEpochMs: Long,
    @ColumnInfo(name = "expires_at_epoch_ms")
    val expiresAtEpochMs: Long? = null,
    @ColumnInfo(name = "local_audio_path")
    val localAudioPath: String? = null,
    @ColumnInfo(name = "title_hi", defaultValue = "")
    val titleHi: String = "",
    @ColumnInfo(name = "body_hi", defaultValue = "")
    val bodyHi: String = "",
) {
    fun toDomain(): CachedNotice =
        CachedNotice(
            id = id,
            tenantId = tenantId,
            category = category,
            title = title,
            body = body,
            audioAssetId = audioAssetId,
            publishAtIso = publishAtIso,
            expiresAtIso = expiresAtIso,
            updatedAtIso = updatedAtIso,
            fetchedAtEpochMs = fetchedAtEpochMs,
            expiresAtEpochMs = expiresAtEpochMs,
            localAudioPath = localAudioPath,
            titleHi = titleHi,
            bodyHi = bodyHi,
        )
}

@Entity(
    tableName = "cached_scheme",
    indices = [
        Index(value = ["tombstoned", "updated_at_iso"]),
    ],
)
data class CachedSchemeEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "source_url")
    val sourceUrl: String,
    @ColumnInfo(name = "publisher")
    val publisher: String,
    @ColumnInfo(name = "language")
    val language: String,
    @ColumnInfo(name = "sector")
    val sector: String,
    @ColumnInfo(name = "verified_at_iso")
    val verifiedAtIso: String?,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "updated_at_iso")
    val updatedAtIso: String,
    @ColumnInfo(name = "tombstoned")
    val tombstoned: Int,
    @ColumnInfo(name = "fetched_at_epoch_ms")
    val fetchedAtEpochMs: Long,
) {
    fun toDomain(): CachedScheme =
        CachedScheme(
            id = id,
            title = title,
            sourceUrl = sourceUrl,
            publisher = publisher,
            language = language,
            sector = sector,
            verifiedAtIso = verifiedAtIso,
            status = status,
            updatedAtIso = updatedAtIso,
            fetchedAtEpochMs = fetchedAtEpochMs,
        )
}
