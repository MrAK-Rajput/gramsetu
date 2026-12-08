package com.gramsetu.core.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.CachedNoticeEntity
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.SyncCursorEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Migration3To4Test {
    @Test
    fun `migration 3 to 4 preserves v3 outbox and enables sync_cursor and cached_notice`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_3_4.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            seedLegacyV3Database(dbFile)

            val migratedDb =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                assertEquals(1, migratedDb.outboxDao().observePendingCount().first())
                migratedDb.deltaSyncDao().applyNoticeDeltaBatch(
                    upserts =
                        listOf(
                            CachedNoticeEntity(
                                id = "n-1",
                                tenantId = "gp-1",
                                category = "water",
                                title = "Water Supply",
                                body = "Daily supply 6-9 AM",
                                audioAssetId = null,
                                publishAtIso = "2026-12-09T00:00:00Z",
                                expiresAtIso = null,
                                updatedAtIso = "2026-12-09T00:00:00Z",
                                tombstoned = 0,
                                fetchedAtEpochMs = 100L,
                            ),
                        ),
                    tombstoneIds = emptyList(),
                    cursorEntity = SyncCursorEntity("gp-1", "notices", "cur-1", 100L, null),
                )
                val notices = migratedDb.deltaSyncDao().observeActiveNotices("gp-1").first()
                assertTrue(notices.any { it.id == "n-1" && it.title == "Water Supply" })
            } finally {
                migratedDb.close()
                context.deleteDatabase(dbName)
            }
        }

    private fun seedLegacyV3Database(dbFile: java.io.File) {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v3 ->
            v3.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `profiles` (
                    `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `username` TEXT NOT NULL,
                    `display_name` TEXT NOT NULL, `pin_hash` TEXT NOT NULL, `pin_salt` TEXT NOT NULL,
                    `language` TEXT NOT NULL, `ward` TEXT, `role` TEXT NOT NULL,
                    `failed_pin_attempts` INTEGER NOT NULL, `locked_until_epoch_ms` INTEGER,
                    `is_active_session` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            v3.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                    "ON `profiles` (`tenant_id`, `username`)",
            )
            v3.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `consent_local` (
                    `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `user_id` TEXT,
                    `beneficiary_id` TEXT NOT NULL, `beneficiary_name` TEXT NOT NULL,
                    `operator_id` TEXT, `purpose` TEXT NOT NULL, `mode` TEXT NOT NULL,
                    `consent_granted` INTEGER NOT NULL, `sync_status` TEXT NOT NULL,
                    `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            v3.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                    "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
            )
            v3.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `outbox` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `entity_type` TEXT NOT NULL, `entity_uuid` TEXT NOT NULL,
                    `payload_json` TEXT NOT NULL, `state` TEXT NOT NULL,
                    `attempts` INTEGER NOT NULL, `next_retry_at_epoch_ms` INTEGER NOT NULL,
                    `last_error` TEXT, `created_at_epoch_ms` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            v3.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_entity_uuid` ON `outbox` (`entity_uuid`)",
            )
            v3.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_outbox_state_next_retry_at_epoch_ms` " +
                    "ON `outbox` (`state`, `next_retry_at_epoch_ms`)",
            )
            v3.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `grievance_local` (
                    `client_uuid` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                    `reporter_id` TEXT NOT NULL, `operator_id` TEXT,
                    `consent_log_id` TEXT, `channel` TEXT NOT NULL,
                    `category` TEXT NOT NULL, `description` TEXT NOT NULL,
                    `media_asset_ids_json` TEXT NOT NULL, `local_media_paths_json` TEXT NOT NULL,
                    `latitude` REAL, `longitude` REAL, `sync_status` TEXT NOT NULL,
                    `server_tracking_id` TEXT, `created_at_epoch_ms` INTEGER NOT NULL,
                    `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`client_uuid`)
                )
                """.trimIndent(),
            )
            v3.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_grievance_local_tenant_id_created_at_epoch_ms` " +
                    "ON `grievance_local` (`tenant_id`, `created_at_epoch_ms`)",
            )
            v3.execSQL(
                "INSERT INTO `outbox` VALUES (1, 'grievance', 'u-v3', '{}', 'SAVED_ON_DEVICE', 0, 0, NULL, 10)",
            )
            v3.version = 3
        }
    }
}
