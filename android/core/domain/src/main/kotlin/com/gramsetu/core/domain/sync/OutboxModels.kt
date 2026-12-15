package com.gramsetu.core.domain.sync

import com.gramsetu.core.domain.model.SyncStatus

enum class OutboxEntityType(val wireValue: String) {
    GRIEVANCE("grievance"),
    CONSENT("consent"),
    INSPECTION_REPORT("inspection_report"),
    ;

    companion object {
        fun fromWireValue(value: String): OutboxEntityType {
            return entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: GRIEVANCE
        }
    }
}

data class OutboxItem(
    val id: Long,
    val entityType: OutboxEntityType,
    val entityUuid: String,
    val payloadJson: String,
    val state: SyncStatus,
    val attempts: Int,
    val nextRetryAtEpochMs: Long,
    val lastError: String?,
    val createdAtEpochMs: Long,
)

data class GrievanceDraft(
    val clientUuid: String,
    val tenantId: String,
    val reporterId: String,
    val operatorId: String?,
    val consentLogId: String?,
    val channel: String,
    val category: String,
    val description: String,
    val mediaAssetIds: List<String> = emptyList(),
    val localMediaPaths: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationLabel: String? = null,
    val syncStatus: SyncStatus,
    val serverTrackingId: String? = null,
    val lastError: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)
