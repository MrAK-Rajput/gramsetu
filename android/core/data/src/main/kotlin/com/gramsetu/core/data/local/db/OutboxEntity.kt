package com.gramsetu.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.sync.OutboxEntityType
import com.gramsetu.core.domain.sync.OutboxItem

@Entity(
    tableName = "outbox",
    indices = [
        Index(value = ["entity_uuid"], unique = true),
        Index(value = ["state", "next_retry_at_epoch_ms"]),
        Index(value = ["owner_profile_id", "state"]),
    ],
)
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "entity_type")
    val entityType: String,
    @ColumnInfo(name = "entity_uuid")
    val entityUuid: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "state")
    val state: String,
    @ColumnInfo(name = "attempts")
    val attempts: Int = 0,
    @ColumnInfo(name = "next_retry_at_epoch_ms")
    val nextRetryAtEpochMs: Long = 0L,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "owner_profile_id", defaultValue = "")
    val ownerProfileId: String = "",
) {
    fun toDomain(): OutboxItem {
        return OutboxItem(
            id = id,
            entityType = OutboxEntityType.fromWireValue(entityType),
            entityUuid = entityUuid,
            payloadJson = payloadJson,
            state = runCatching { SyncStatus.valueOf(state) }.getOrDefault(SyncStatus.SAVED_ON_DEVICE),
            attempts = attempts,
            nextRetryAtEpochMs = nextRetryAtEpochMs,
            lastError = lastError,
            createdAtEpochMs = createdAtEpochMs,
        )
    }
}
