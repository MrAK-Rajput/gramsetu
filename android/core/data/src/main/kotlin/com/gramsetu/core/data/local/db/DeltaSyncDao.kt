package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DeltaSyncDao {
    @Query("SELECT * FROM sync_cursor WHERE tenant_id = :tenantId AND resource = :resource LIMIT 1")
    fun observeCursor(
        tenantId: String,
        resource: String,
    ): Flow<SyncCursorEntity?>

    @Query("SELECT * FROM sync_cursor WHERE tenant_id = :tenantId AND resource = :resource LIMIT 1")
    suspend fun getCursor(
        tenantId: String,
        resource: String,
    ): SyncCursorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCursor(entity: SyncCursorEntity)

    @Query(
        "SELECT * FROM cached_notice WHERE tenant_id = :tenantId AND tombstoned = 0 " +
            "ORDER BY updated_at_iso DESC",
    )
    fun observeActiveNotices(tenantId: String): Flow<List<CachedNoticeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotices(notices: List<CachedNoticeEntity>)

    @Query("UPDATE cached_notice SET tombstoned = 1 WHERE tenant_id = :tenantId AND id IN (:ids)")
    suspend fun markNoticesTombstoned(
        tenantId: String,
        ids: List<String>,
    )

    @Transaction
    suspend fun applyNoticeDeltaBatch(
        upserts: List<CachedNoticeEntity>,
        tombstoneIds: List<String>,
        cursorEntity: SyncCursorEntity,
    ) {
        if (upserts.isNotEmpty()) {
            upsertNotices(upserts)
        }
        if (tombstoneIds.isNotEmpty()) {
            markNoticesTombstoned(cursorEntity.tenantId, tombstoneIds)
        }
        upsertCursor(cursorEntity)
    }

    @Query("SELECT * FROM cached_scheme WHERE tombstoned = 0 ORDER BY updated_at_iso DESC")
    fun observeActiveSchemes(): Flow<List<CachedSchemeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSchemes(schemes: List<CachedSchemeEntity>)

    @Query("UPDATE cached_scheme SET tombstoned = 1 WHERE id IN (:ids)")
    suspend fun markSchemesTombstoned(ids: List<String>)

    @Transaction
    suspend fun applySchemeDeltaBatch(
        upserts: List<CachedSchemeEntity>,
        tombstoneIds: List<String>,
        cursorEntity: SyncCursorEntity,
    ) {
        if (upserts.isNotEmpty()) {
            upsertSchemes(upserts)
        }
        if (tombstoneIds.isNotEmpty()) {
            markSchemesTombstoned(tombstoneIds)
        }
        upsertCursor(cursorEntity)
    }
}
