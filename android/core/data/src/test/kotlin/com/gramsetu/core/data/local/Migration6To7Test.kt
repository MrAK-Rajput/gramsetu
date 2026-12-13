package com.gramsetu.core.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.CachedSchemeEntity
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.SyncCursorEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration6To7Test {
    @Test
    fun `migration 6 to 7 preserves v6 data and adds cached_scheme table`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_6_7.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            seedLegacyV6Database(dbFile)

            val migratedDb =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                verifyMigratedDatabase(migratedDb)
            } finally {
                migratedDb.close()
                context.deleteDatabase(dbName)
            }
        }

    private suspend fun verifyMigratedDatabase(migratedDb: GramSetuDatabase) {
        assertEquals(listOf("d-v6"), migratedDb.hubDao().observeDirectory("gp-1").first().map { it.id })
        assertEquals(
            listOf("task-v6"),
            migratedDb.inspectionDao().observeAssignedTasks("gp-1", "fw-1").first().map { it.id },
        )

        val scheme =
            CachedSchemeEntity(
                id = "sch-1",
                title = "PM-KISAN Installment 2026",
                sourceUrl = "https://pmkisan.gov.in",
                publisher = "Ministry of Agriculture",
                language = "hi",
                sector = "agriculture",
                verifiedAtIso = "2026-12-09T09:00:00Z",
                status = "verified",
                updatedAtIso = "2026-12-09T09:00:00Z",
                tombstoned = 0,
                fetchedAtEpochMs = 3_000L,
            )
        migratedDb.deltaSyncDao().applySchemeDeltaBatch(
            upserts = listOf(scheme),
            tombstoneIds = emptyList(),
            cursorEntity =
                SyncCursorEntity(
                    tenantId = "gp-1",
                    resource = "schemes",
                    cursor = "sch-cur-1",
                    lastFetchedAtEpochMs = 3_000L,
                    lastSyncError = null,
                ),
        )
        assertEquals(listOf("sch-1"), migratedDb.deltaSyncDao().observeActiveSchemes().first().map { it.id })

        migratedDb.deltaSyncDao().applySchemeDeltaBatch(
            upserts = emptyList(),
            tombstoneIds = listOf("sch-1"),
            cursorEntity =
                SyncCursorEntity(
                    tenantId = "gp-1",
                    resource = "schemes",
                    cursor = "sch-cur-2",
                    lastFetchedAtEpochMs = 4_000L,
                    lastSyncError = null,
                ),
        )
        assertEquals(emptyList<String>(), migratedDb.deltaSyncDao().observeActiveSchemes().first().map { it.id })
    }

    private fun seedLegacyV6Database(dbFile: File) {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v6 ->
            seedCoreAndOutboxTables(v6)
            seedHubNoticeTables(v6)
            seedInspectionTables(v6)
            v6.version = 6
        }
    }

    private fun seedCoreAndOutboxTables(v6: SQLiteDatabase) {
        v6.execSQL(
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
        v6.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                "ON `profiles` (`tenant_id`, `username`)",
        )
        v6.execSQL(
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
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
        v6.execSQL(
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
        v6.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_entity_uuid` ON `outbox` (`entity_uuid`)")
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_outbox_state_next_retry_at_epoch_ms` " +
                "ON `outbox` (`state`, `next_retry_at_epoch_ms`)",
        )
        v6.execSQL(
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
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_grievance_local_tenant_id_created_at_epoch_ms` " +
                "ON `grievance_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
    }

    private fun seedHubNoticeTables(v6: SQLiteDatabase) {
        v6.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_cursor` (
                `tenant_id` TEXT NOT NULL, `resource` TEXT NOT NULL,
                `cursor` TEXT, `last_fetched_at_epoch_ms` INTEGER,
                `last_sync_error` TEXT, PRIMARY KEY(`tenant_id`, `resource`)
            )
            """.trimIndent(),
        )
        v6.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_notice` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `category` TEXT NOT NULL, `title` TEXT NOT NULL,
                `body` TEXT NOT NULL, `audio_asset_id` TEXT,
                `publish_at_iso` TEXT NOT NULL, `expires_at_iso` TEXT,
                `updated_at_iso` TEXT NOT NULL, `tombstoned` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL,
                `expires_at_epoch_ms` INTEGER, `local_audio_path` TEXT, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_notice_tenant_id_tombstoned_updated_at_iso` " +
                "ON `cached_notice` (`tenant_id`, `tombstoned`, `updated_at_iso`)",
        )
        v6.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_directory` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `name` TEXT NOT NULL, `role_type` TEXT NOT NULL,
                `contact` TEXT NOT NULL, `latitude` REAL, `longitude` REAL,
                `updated_at_iso` TEXT NOT NULL, `fetched_at_epoch_ms` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_directory_tenant_id_role_type_name` " +
                "ON `cached_directory` (`tenant_id`, `role_type`, `name`)",
        )
        v6.execSQL(
            "INSERT INTO `cached_directory` VALUES " +
                "('d-v6', 'gp-1', 'Rampur ANM', 'anm', '999', NULL, NULL, '2026-12-09T00:00:00Z', 500)",
        )
        v6.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_work` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `title` TEXT NOT NULL, `status` TEXT NOT NULL,
                `budget_text` TEXT NOT NULL, `latitude` REAL, `longitude` REAL,
                `updated_at_iso` TEXT NOT NULL, `fetched_at_epoch_ms` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_work_tenant_id_updated_at_iso` " +
                "ON `cached_work` (`tenant_id`, `updated_at_iso`)",
        )
        v6.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_feed` (
                `tenant_id` TEXT NOT NULL, `source_type` TEXT NOT NULL,
                `payload_json` TEXT NOT NULL, `fetched_at_iso` TEXT NOT NULL,
                `expires_at_iso` TEXT, `stale` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`tenant_id`, `source_type`)
            )
            """.trimIndent(),
        )
    }

    private fun seedInspectionTables(v6: SQLiteDatabase) {
        v6.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `inspection_task_local` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `assignee_id` TEXT NOT NULL,
                `title` TEXT NOT NULL, `checklist_json` TEXT NOT NULL,
                `completed_checklist_json` TEXT NOT NULL, `latitude` REAL, `longitude` REAL,
                `status` TEXT NOT NULL, `due_at_iso` TEXT, `updated_at_iso` TEXT NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_inspection_task_local_tenant_id_assignee_id_updated_at_iso` " +
                "ON `inspection_task_local` (`tenant_id`, `assignee_id`, `updated_at_iso`)",
        )
        v6.execSQL(
            "INSERT INTO `inspection_task_local` VALUES " +
                "('task-v6', 'gp-1', 'fw-1', 'Check Handpump', '[]', '[]', " +
                "NULL, NULL, 'assigned', NULL, '2026-12-09T00:00:00Z', 500)",
        )
        v6.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `inspection_report_local` (
                `client_uuid` TEXT NOT NULL, `task_id` TEXT NOT NULL,
                `tenant_id` TEXT NOT NULL, `author_id` TEXT NOT NULL,
                `notes` TEXT NOT NULL, `local_evidence_paths_json` TEXT NOT NULL,
                `evidence_asset_ids_json` TEXT NOT NULL, `checklist_completed_json` TEXT NOT NULL,
                `latitude` REAL, `longitude` REAL, `mark_completed` INTEGER NOT NULL,
                `sync_status` TEXT NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL,
                PRIMARY KEY(`client_uuid`)
            )
            """.trimIndent(),
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_inspection_report_local_task_id_created_at_epoch_ms` " +
                "ON `inspection_report_local` (`task_id`, `created_at_epoch_ms`)",
        )
    }
}
