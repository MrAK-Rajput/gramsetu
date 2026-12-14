package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY created_at_epoch_ms ASC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE is_active_session = 1 LIMIT 1")
    fun observeActive(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profiles WHERE is_active_session = 1 LIMIT 1")
    suspend fun getActive(): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE id = :profileId LIMIT 1")
    suspend fun getById(profileId: String): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE tenant_id = :tenantId AND username = :username LIMIT 1")
    suspend fun getByUsername(
        tenantId: String,
        username: String,
    ): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :profileId")
    suspend fun deleteById(profileId: String)

    @Query(
        "UPDATE profiles SET failed_pin_attempts = :attempts, " +
            "locked_until_epoch_ms = :lockedUntil WHERE id = :profileId",
    )
    suspend fun updateFailureState(
        profileId: String,
        attempts: Int,
        lockedUntil: Long?,
    )

    @Query("UPDATE profiles SET is_active_session = 0")
    suspend fun clearAllActiveSessions()

    @Query(
        "UPDATE profiles SET is_active_session = 1, failed_pin_attempts = 0, locked_until_epoch_ms = NULL " +
            "WHERE id = :profileId",
    )
    suspend fun markActiveSession(profileId: String)

    @Transaction
    suspend fun insertAndActivate(entity: ProfileEntity) {
        clearAllActiveSessions()
        insert(entity.copy(isActiveSession = true))
    }

    @Transaction
    suspend fun upsertAndActivate(entity: ProfileEntity) {
        clearAllActiveSessions()
        upsert(entity.copy(isActiveSession = true))
    }

    @Transaction
    suspend fun activateProfile(profileId: String) {
        clearAllActiveSessions()
        markActiveSession(profileId)
    }
}
