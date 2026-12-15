package com.gramsetu.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.sync.GrievanceDraft
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(
    tableName = "grievance_local",
    indices = [
        Index(value = ["tenant_id", "created_at_epoch_ms"]),
    ],
)
data class GrievanceLocalEntity(
    @PrimaryKey
    @ColumnInfo(name = "client_uuid")
    val clientUuid: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "reporter_id")
    val reporterId: String,
    @ColumnInfo(name = "operator_id")
    val operatorId: String?,
    @ColumnInfo(name = "consent_log_id")
    val consentLogId: String?,
    @ColumnInfo(name = "channel")
    val channel: String,
    @ColumnInfo(name = "category")
    val category: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "media_asset_ids_json")
    val mediaAssetIdsJson: String,
    @ColumnInfo(name = "local_media_paths_json")
    val localMediaPathsJson: String,
    @ColumnInfo(name = "latitude")
    val latitude: Double?,
    @ColumnInfo(name = "longitude")
    val longitude: Double?,
    @ColumnInfo(name = "location_label")
    val locationLabel: String? = null,
    @ColumnInfo(name = "sync_status")
    val syncStatus: String,
    @ColumnInfo(name = "server_tracking_id")
    val serverTrackingId: String?,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
) {
    fun toDomain(json: Json = Json): GrievanceDraft {
        val assetIds = runCatching { json.decodeFromString<List<String>>(mediaAssetIdsJson) }.getOrDefault(emptyList())
        val localPaths =
            runCatching { json.decodeFromString<List<String>>(localMediaPathsJson) }.getOrDefault(emptyList())
        return GrievanceDraft(
            clientUuid = clientUuid,
            tenantId = tenantId,
            reporterId = reporterId,
            operatorId = operatorId,
            consentLogId = consentLogId,
            channel = channel,
            category = category,
            description = description,
            mediaAssetIds = assetIds,
            localMediaPaths = localPaths,
            latitude = latitude,
            longitude = longitude,
            locationLabel = locationLabel,
            syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.SAVED_ON_DEVICE),
            serverTrackingId = serverTrackingId,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    companion object {
        fun encodeList(
            values: List<String>,
            json: Json = Json,
        ): String = json.encodeToString(values)
    }
}
