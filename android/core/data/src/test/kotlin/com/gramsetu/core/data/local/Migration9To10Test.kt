package com.gramsetu.core.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.domain.repository.CreateGrievanceOfflineInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration9To10Test {
    @Test
    fun `migration 9 to 10 preserves v9 grievances and adds location_label`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_9_10.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            seedV9Database(dbFile)

            val db =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                val repo = RoomOutboxRepository(db.outboxDao(), Json)
                val existing = repo.observeGrievancesForProfile("gp-1", "p-1").first().single()
                assertEquals(null, existing.locationLabel)

                val saved =
                    repo.saveGrievanceOffline(
                        CreateGrievanceOfflineInput(
                            tenantId = "gp-1",
                            reporterId = "p-1",
                            operatorId = null,
                            consentLogId = null,
                            channel = "app",
                            category = "water",
                            description = "Handpump near temple",
                            locationLabel = "Ward 2 - Temple Square",
                        ),
                    )
                assertEquals("Ward 2 - Temple Square", saved.locationLabel)
            } finally {
                db.close()
                context.deleteDatabase(dbName)
            }
        }

    private fun seedV9Database(dbFile: File) {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v9 ->
            createV9AuthAndOutboxTables(v9)
            createV9HubAndInspectionTables(v9)
            v9.execSQL(
                "INSERT INTO `grievance_local` VALUES " +
                    "('g-v9', 'gp-1', 'p-1', NULL, NULL, 'text', 'water', 'Legacy v9 complaint', " +
                    "'[]', '[]', NULL, NULL, 'SAVED_ON_DEVICE', NULL, 10, 10)",
            )
            v9.version = 9
        }
    }

    private fun createV9AuthAndOutboxTables(v9: SQLiteDatabase) {
        v9.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `profiles` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `tenant_name` TEXT NOT NULL DEFAULT '',
                `username` TEXT NOT NULL, `display_name` TEXT NOT NULL, `pin_hash` TEXT NOT NULL,
                `pin_salt` TEXT NOT NULL, `language` TEXT NOT NULL, `ward` TEXT,
                `role` TEXT NOT NULL, `failed_pin_attempts` INTEGER NOT NULL,
                `locked_until_epoch_ms` INTEGER, `is_active_session` INTEGER NOT NULL,
                `sync_linked` INTEGER NOT NULL DEFAULT 0,
                `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v9.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                "ON `profiles` (`tenant_id`, `username`)",
        )
        v9.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `consent_local` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `user_id` TEXT,
                `beneficiary_id` TEXT NOT NULL, `beneficiary_name` TEXT NOT NULL,
                `operator_id` TEXT, `purpose` TEXT NOT NULL, `mode` TEXT NOT NULL,
                `consent_granted` INTEGER NOT NULL, `sync_status` TEXT NOT NULL,
                `created_at_epoch_ms` INTEGER NOT NULL, `server_consent_id` TEXT,
                `withdrawn_at_epoch_ms` INTEGER, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
        v9.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `outbox` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `entity_type` TEXT NOT NULL, `entity_uuid` TEXT NOT NULL,
                `payload_json` TEXT NOT NULL, `state` TEXT NOT NULL,
                `attempts` INTEGER NOT NULL, `next_retry_at_epoch_ms` INTEGER NOT NULL,
                `last_error` TEXT, `created_at_epoch_ms` INTEGER NOT NULL,
                `owner_profile_id` TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        v9.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_entity_uuid` ON `outbox` (`entity_uuid`)")
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_outbox_state_next_retry_at_epoch_ms` " +
                "ON `outbox` (`state`, `next_retry_at_epoch_ms`)",
        )
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_outbox_owner_profile_id_state` " +
                "ON `outbox` (`owner_profile_id`, `state`)",
        )
        v9.execSQL(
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
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_grievance_local_tenant_id_created_at_epoch_ms` " +
                "ON `grievance_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
    }

    private fun createV9HubAndInspectionTables(v9: SQLiteDatabase) {
        v9.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_cursor` (
                `tenant_id` TEXT NOT NULL, `resource` TEXT NOT NULL,
                `cursor` TEXT, `last_fetched_at_epoch_ms` INTEGER,
                `last_sync_error` TEXT, PRIMARY KEY(`tenant_id`, `resource`)
            )
            """.trimIndent(),
        )
        v9.execSQL(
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
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_notice_tenant_id_tombstoned_updated_at_iso` " +
                "ON `cached_notice` (`tenant_id`, `tombstoned`, `updated_at_iso`)",
        )
        v9.execSQL(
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
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_directory_tenant_id_role_type_name` " +
                "ON `cached_directory` (`tenant_id`, `role_type`, `name`)",
        )
        createV9RemainingTables(v9)
    }

    private fun createV9RemainingTables(v9: SQLiteDatabase) {
        v9.execSQL(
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
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_work_tenant_id_updated_at_iso` " +
                "ON `cached_work` (`tenant_id`, `updated_at_iso`)",
        )
        v9.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_feed` (
                `tenant_id` TEXT NOT NULL, `source_type` TEXT NOT NULL,
                `payload_json` TEXT NOT NULL, `fetched_at_iso` TEXT NOT NULL,
                `expires_at_iso` TEXT, `stale` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`tenant_id`, `source_type`)
            )
            """.trimIndent(),
        )
        v9.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_scheme` (
                `id` TEXT NOT NULL, `title` TEXT NOT NULL,
                `source_url` TEXT NOT NULL, `publisher` TEXT NOT NULL,
                `language` TEXT NOT NULL, `sector` TEXT NOT NULL,
                `verified_at_iso` TEXT, `status` TEXT NOT NULL,
                `updated_at_iso` TEXT NOT NULL, `tombstoned` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_scheme_tombstoned_updated_at_iso` " +
                "ON `cached_scheme` (`tombstoned`, `updated_at_iso`)",
        )
        v9.execSQL(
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
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_inspection_task_local_tenant_id_assignee_id_updated_at_iso` " +
                "ON `inspection_task_local` (`tenant_id`, `assignee_id`, `updated_at_iso`)",
        )
        v9.execSQL(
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
        v9.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_inspection_report_local_task_id_created_at_epoch_ms` " +
                "ON `inspection_report_local` (`task_id`, `created_at_epoch_ms`)",
        )
    }
}
