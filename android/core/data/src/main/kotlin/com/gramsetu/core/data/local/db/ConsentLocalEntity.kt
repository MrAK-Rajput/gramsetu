package com.gramsetu.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.ConsentRecord
import com.gramsetu.core.domain.model.SyncStatus

@Entity(
    tableName = "consent_local",
    indices = [
        Index(value = ["tenant_id", "created_at_epoch_ms"]),
    ],
)
data class ConsentLocalEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "user_id")
    val userId: String?,
    @ColumnInfo(name = "beneficiary_id")
    val beneficiaryId: String,
    @ColumnInfo(name = "beneficiary_name")
    val beneficiaryName: String,
    @ColumnInfo(name = "operator_id")
    val operatorId: String?,
    @ColumnInfo(name = "purpose")
    val purpose: String,
    @ColumnInfo(name = "mode")
    val mode: String,
    @ColumnInfo(name = "consent_granted")
    val consentGranted: Boolean,
    @ColumnInfo(name = "sync_status")
    val syncStatus: String,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "server_consent_id")
    val serverConsentId: String? = null,
    @ColumnInfo(name = "withdrawn_at_epoch_ms")
    val withdrawnAtEpochMs: Long? = null,
) {
    fun toDomain(): ConsentRecord {
        return ConsentRecord(
            id = id,
            tenantId = tenantId,
            userId = userId,
            beneficiaryId = beneficiaryId,
            beneficiaryName = beneficiaryName,
            operatorId = operatorId,
            purpose = purpose,
            mode = ConsentMode.fromWireValue(mode),
            consentGranted = consentGranted,
            syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.SAVED_ON_DEVICE),
            createdAtEpochMs = createdAtEpochMs,
            serverConsentId = serverConsentId,
            withdrawnAtEpochMs = withdrawnAtEpochMs,
        )
    }
}
