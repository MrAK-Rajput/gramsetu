package com.gramsetu.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.PublicWorkItem

@Entity(
    tableName = "cached_directory",
    indices = [
        Index(value = ["tenant_id", "role_type", "name"]),
    ],
)
data class CachedDirectoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "role_type")
    val roleType: String,
    @ColumnInfo(name = "contact")
    val contact: String,
    @ColumnInfo(name = "latitude")
    val latitude: Double?,
    @ColumnInfo(name = "longitude")
    val longitude: Double?,
    @ColumnInfo(name = "updated_at_iso")
    val updatedAtIso: String,
    @ColumnInfo(name = "fetched_at_epoch_ms")
    val fetchedAtEpochMs: Long,
) {
    fun toDomain(): DirectoryItem =
        DirectoryItem(
            id = id,
            tenantId = tenantId,
            name = name,
            roleType = roleType,
            contact = contact,
            latitude = latitude,
            longitude = longitude,
            updatedAtIso = updatedAtIso,
            fetchedAtEpochMs = fetchedAtEpochMs,
        )
}

@Entity(
    tableName = "cached_work",
    indices = [
        Index(value = ["tenant_id", "updated_at_iso"]),
    ],
)
data class CachedWorkEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "budget_text")
    val budgetText: String,
    @ColumnInfo(name = "latitude")
    val latitude: Double?,
    @ColumnInfo(name = "longitude")
    val longitude: Double?,
    @ColumnInfo(name = "updated_at_iso")
    val updatedAtIso: String,
    @ColumnInfo(name = "fetched_at_epoch_ms")
    val fetchedAtEpochMs: Long,
) {
    fun toDomain(): PublicWorkItem =
        PublicWorkItem(
            id = id,
            tenantId = tenantId,
            title = title,
            status = status,
            budgetText = budgetText,
            latitude = latitude,
            longitude = longitude,
            updatedAtIso = updatedAtIso,
            fetchedAtEpochMs = fetchedAtEpochMs,
        )
}

@Entity(
    tableName = "cached_feed",
    primaryKeys = ["tenant_id", "source_type"],
)
data class CachedFeedEntity(
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "source_type")
    val sourceType: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "fetched_at_iso")
    val fetchedAtIso: String,
    @ColumnInfo(name = "expires_at_iso")
    val expiresAtIso: String?,
    @ColumnInfo(name = "stale")
    val stale: Int,
    @ColumnInfo(name = "fetched_at_epoch_ms")
    val fetchedAtEpochMs: Long,
)
