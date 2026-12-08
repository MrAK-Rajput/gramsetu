package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConsentDao {
    @Query(
        "SELECT * FROM consent_local WHERE tenant_id = :tenantId " +
            "ORDER BY created_at_epoch_ms DESC",
    )
    fun observeByTenant(tenantId: String): Flow<List<ConsentLocalEntity>>

    @Query("SELECT * FROM consent_local WHERE id = :consentId LIMIT 1")
    suspend fun getById(consentId: String): ConsentLocalEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ConsentLocalEntity)
}
