package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutbox(entity: OutboxEntity): Long

    @Query("UPDATE consent_local SET withdrawn_at_epoch_ms = :withdrawnAtEpochMs WHERE id = :consentId")
    suspend fun markWithdrawn(
        consentId: String,
        withdrawnAtEpochMs: Long,
    )

    @Transaction
    suspend fun insertConsentWithOutbox(
        consent: ConsentLocalEntity,
        outbox: OutboxEntity,
    ) {
        insert(consent)
        insertOutbox(outbox)
    }
}
