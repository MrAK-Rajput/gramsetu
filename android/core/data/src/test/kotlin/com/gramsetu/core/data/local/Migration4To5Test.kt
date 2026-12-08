package com.gramsetu.core.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.CachedDirectoryEntity
import com.gramsetu.core.data.local.db.CachedFeedEntity
import com.gramsetu.core.data.local.db.CachedWorkEntity
import com.gramsetu.core.data.local.db.GramSetuDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration4To5Test {
    @Test
    fun `migration 4 to 5 preserves v4 notices and adds hub cache tables`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_4_5.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            seedLegacyV4Database(dbFile)

            val migratedDb =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                val activeNotices =
                    migratedDb.hubDao().observeNonExpiredNotices("gp-1", 1_000L).first()
                assertEquals(listOf("n-v4"), activeNotices.map { it.id })

                migratedDb.hubDao().replaceDirectoryForTenant(
                    "gp-1",
                    listOf(
                        CachedDirectoryEntity(
                            id = "d-1",
                            tenantId = "gp-1",
                            name = "Asha ANM",
                            roleType = "anm",
                            contact = "9900112233",
                            latitude = 27.57,
                            longitude = 80.68,
                            updatedAtIso = "2026-12-09T00:00:00Z",
                            fetchedAtEpochMs = 1_000L,
                        ),
                    ),
                )
                migratedDb.hubDao().replaceWorksForTenant(
                    "gp-1",
                    listOf(
                        CachedWorkEntity(
                            id = "w-1",
                            tenantId = "gp-1",
                            title = "Culvert Repair",
                            status = "in_progress",
                            budgetText = "INR 50,000",
                            latitude = null,
                            longitude = null,
                            updatedAtIso = "2026-12-09T00:00:00Z",
                            fetchedAtEpochMs = 1_000L,
                        ),
                    ),
                )
                migratedDb.hubDao().upsertFeed(
                    CachedFeedEntity("gp-1", "weather", "{}", "2026-12-09T00:00:00Z", null, 0, 1_000L),
                )
                assertEquals(1, migratedDb.hubDao().observeDirectory("gp-1").first().size)
                assertEquals(1, migratedDb.hubDao().observeWorks("gp-1").first().size)
                assertNotNull(migratedDb.hubDao().observeFeed("gp-1", "weather").first())
            } finally {
                migratedDb.close()
                context.deleteDatabase(dbName)
            }
        }

    private fun seedLegacyV4Database(dbFile: File) {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v4 ->
            v4.execSQL(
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
            v4.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                    "ON `profiles` (`tenant_id`, `username`)",
            )
            v4.execSQL(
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
            v4.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                    "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
            )
            v4.execSQL(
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
            v4.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_entity_uuid` ON `outbox` (`entity_uuid`)")
            v4.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_outbox_state_next_retry_at_epoch_ms` " +
                    "ON `outbox` (`state`, `next_retry_at_epoch_ms`)",
            )
            v4.execSQL(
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
            v4.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_grievance_local_tenant_id_created_at_epoch_ms` " +
                    "ON `grievance_local` (`tenant_id`, `created_at_epoch_ms`)",
            )
            seedV4DeltaTables(v4)
            v4.version = 4
        }
    }

    private fun seedV4DeltaTables(v4: SQLiteDatabase) {
        v4.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_cursor` (
                `tenant_id` TEXT NOT NULL, `resource` TEXT NOT NULL,
                `cursor` TEXT, `last_fetched_at_epoch_ms` INTEGER,
                `last_sync_error` TEXT, PRIMARY KEY(`tenant_id`, `resource`)
            )
            """.trimIndent(),
        )
        v4.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_notice` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `category` TEXT NOT NULL, `title` TEXT NOT NULL,
                `body` TEXT NOT NULL, `audio_asset_id` TEXT,
                `publish_at_iso` TEXT NOT NULL, `expires_at_iso` TEXT,
                `updated_at_iso` TEXT NOT NULL, `tombstoned` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v4.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_notice_tenant_id_tombstoned_updated_at_iso` " +
                "ON `cached_notice` (`tenant_id`, `tombstoned`, `updated_at_iso`)",
        )
        v4.execSQL(
            "INSERT INTO `cached_notice` VALUES " +
                "('n-v4','gp-1','water','Legacy Notice','Still active',NULL,'2026-12-01T00:00:00Z'," +
                "NULL,'2026-12-01T00:00:00Z',0,100)",
        )
    }
}
