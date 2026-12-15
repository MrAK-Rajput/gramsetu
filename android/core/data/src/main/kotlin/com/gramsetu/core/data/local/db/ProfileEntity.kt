package com.gramsetu.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole

@Entity(
    tableName = "profiles",
    indices = [
        Index(value = ["tenant_id", "username"], unique = true),
    ],
)
data class ProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "username")
    val username: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "pin_hash")
    val pinHash: String,
    @ColumnInfo(name = "pin_salt")
    val pinSalt: String,
    @ColumnInfo(name = "language")
    val language: String,
    @ColumnInfo(name = "ward")
    val ward: String?,
    @ColumnInfo(name = "role")
    val role: String,
    @ColumnInfo(name = "failed_pin_attempts")
    val failedPinAttempts: Int = 0,
    @ColumnInfo(name = "locked_until_epoch_ms")
    val lockedUntilEpochMs: Long? = null,
    @ColumnInfo(name = "is_active_session")
    val isActiveSession: Boolean = false,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "tenant_name", defaultValue = "")
    val tenantName: String = "",
    @ColumnInfo(name = "sync_linked", defaultValue = "0")
    val syncLinked: Boolean = false,
) {
    fun toDomain(): UserProfile {
        return UserProfile(
            id = id,
            tenantId = tenantId,
            username = username,
            displayName = displayName,
            language = LanguageCode.fromTag(language) ?: LanguageCode.HINDI,
            ward = ward,
            role = UserRole.fromWireValue(role),
            failedPinAttempts = failedPinAttempts,
            lockedUntilEpochMs = lockedUntilEpochMs,
            isActiveSession = isActiveSession,
            createdAtEpochMs = createdAtEpochMs,
            tenantName = tenantName,
            isServerLinked = syncLinked,
        )
    }
}
