package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface HubDao {
    @Query(
        "SELECT * FROM cached_notice WHERE tenant_id = :tenantId AND tombstoned = 0 " +
            "AND (expires_at_epoch_ms IS NULL OR expires_at_epoch_ms > :nowEpochMs) " +
            "ORDER BY publish_at_iso DESC, updated_at_iso DESC",
    )
    fun observeNonExpiredNotices(
        tenantId: String,
        nowEpochMs: Long,
    ): Flow<List<CachedNoticeEntity>>

    @Query("SELECT * FROM cached_notice WHERE id = :noticeId LIMIT 1")
    suspend fun getNoticeById(noticeId: String): CachedNoticeEntity?

    @Query(
        "UPDATE cached_notice SET tombstoned = 1 WHERE tenant_id = :tenantId " +
            "AND tombstoned = 0 AND expires_at_epoch_ms IS NOT NULL AND expires_at_epoch_ms <= :nowEpochMs",
    )
    suspend fun purgeExpiredNotices(
        tenantId: String,
        nowEpochMs: Long,
    ): Int

    @Query("DELETE FROM cached_notice WHERE tenant_id = :tenantId")
    suspend fun deleteAllNoticesForTenant(tenantId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotices(notices: List<CachedNoticeEntity>)

    @Transaction
    suspend fun replaceNoticesForTenant(
        tenantId: String,
        notices: List<CachedNoticeEntity>,
    ) {
        deleteAllNoticesForTenant(tenantId)
        if (notices.isNotEmpty()) {
            upsertNotices(notices)
        }
    }

    @Query("SELECT * FROM cached_directory WHERE tenant_id = :tenantId ORDER BY role_type ASC, name ASC")
    fun observeDirectory(tenantId: String): Flow<List<CachedDirectoryEntity>>

    @Query("DELETE FROM cached_directory WHERE tenant_id = :tenantId")
    suspend fun deleteDirectoryForTenant(tenantId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDirectory(entries: List<CachedDirectoryEntity>)

    @Transaction
    suspend fun replaceDirectoryForTenant(
        tenantId: String,
        entries: List<CachedDirectoryEntity>,
    ) {
        deleteDirectoryForTenant(tenantId)
        if (entries.isNotEmpty()) {
            insertDirectory(entries)
        }
    }

    @Query("SELECT * FROM cached_work WHERE tenant_id = :tenantId ORDER BY updated_at_iso DESC, title ASC")
    fun observeWorks(tenantId: String): Flow<List<CachedWorkEntity>>

    @Query("DELETE FROM cached_work WHERE tenant_id = :tenantId")
    suspend fun deleteWorksForTenant(tenantId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWorks(works: List<CachedWorkEntity>)

    @Transaction
    suspend fun replaceWorksForTenant(
        tenantId: String,
        works: List<CachedWorkEntity>,
    ) {
        deleteWorksForTenant(tenantId)
        if (works.isNotEmpty()) {
            insertWorks(works)
        }
    }

    @Query("SELECT * FROM cached_feed WHERE tenant_id = :tenantId AND source_type = :sourceType LIMIT 1")
    fun observeFeed(
        tenantId: String,
        sourceType: String,
    ): Flow<CachedFeedEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeed(feed: CachedFeedEntity)
}
