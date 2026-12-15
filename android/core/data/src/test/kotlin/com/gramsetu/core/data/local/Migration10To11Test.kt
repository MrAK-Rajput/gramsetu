package com.gramsetu.core.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.domain.model.LanguageCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration10To11Test {
    @Test
    fun `migration 10 to 11 preserves existing notices and adds bilingual columns`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_10_11.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            seedV10Database(dbFile)

            val db =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                val notices = db.hubDao().observeNonExpiredNotices("gp-1", nowEpochMs = 1_000L).first()
                assertEquals(1, notices.size)
                val existing = notices.single().toDomain()
                assertEquals("Tank Cleaning", existing.localizedTitle(LanguageCode.ENGLISH))
                assertEquals("Tank Cleaning", existing.localizedTitle(LanguageCode.HINDI))

                db.hubDao().upsertNotices(
                    notices.map {
                        it.copy(
                            titleHi = "टंकी सफाई",
                            bodyHi = "कल सुबह टंकी सफाई होगी।",
                        )
                    },
                )
                val updated = db.hubDao().observeNonExpiredNotices("gp-1", nowEpochMs = 1_000L).first().single()
                val domain = updated.toDomain()
                assertEquals("टंकी सफाई", domain.localizedTitle(LanguageCode.HINDI))
                assertEquals("Tank Cleaning", domain.localizedTitle(LanguageCode.ENGLISH))
            } finally {
                db.close()
                context.deleteDatabase(dbName)
            }
        }

    private fun seedV10Database(dbFile: File) {
        val v10 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            v10.version = 10
            createV10CoreTables(v10)
            createV10HubTables(v10)
            createV10InspectionTables(v10)
            v10.execSQL(
                "INSERT INTO `cached_notice` (`id`, `tenant_id`, `category`, `title`, `body`, " +
                    "`audio_asset_id`, `publish_at_iso`, `expires_at_iso`, `updated_at_iso`, " +
                    "`tombstoned`, `fetched_at_epoch_ms`, `expires_at_epoch_ms`, `local_audio_path`) " +
                    "VALUES ('n-1', 'gp-1', 'water', 'Tank Cleaning', 'Sunday morning maintenance.', " +
                    "NULL, '2026-12-01T06:00:00Z', NULL, '2026-12-01T06:00:00Z', 0, 500, NULL, NULL)",
            )
        } finally {
            v10.close()
        }
    }

    private fun createV10CoreTables(v10: SQLiteDatabase) {
        v10.execSQL(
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
        v10.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                "ON `profiles` (`tenant_id`, `username`)",
        )
        v10.execSQL(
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
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `outbox` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `entity_type` TEXT NOT NULL,
                `entity_uuid` TEXT NOT NULL, `payload_json` TEXT NOT NULL, `state` TEXT NOT NULL,
                `attempts` INTEGER NOT NULL, `next_retry_at_epoch_ms` INTEGER NOT NULL,
                `last_error` TEXT, `created_at_epoch_ms` INTEGER NOT NULL,
                `owner_profile_id` TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        v10.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_entity_uuid` ON `outbox` (`entity_uuid`)")
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_outbox_state_next_retry_at_epoch_ms` " +
                "ON `outbox` (`state`, `next_retry_at_epoch_ms`)",
        )
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_outbox_owner_profile_id_state` " +
                "ON `outbox` (`owner_profile_id`, `state`)",
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `grievance_local` (
                `client_uuid` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `reporter_id` TEXT NOT NULL, `operator_id` TEXT,
                `consent_log_id` TEXT, `channel` TEXT NOT NULL,
                `category` TEXT NOT NULL, `description` TEXT NOT NULL,
                `media_asset_ids_json` TEXT NOT NULL, `local_media_paths_json` TEXT NOT NULL,
                `latitude` REAL, `longitude` REAL, `location_label` TEXT,
                `sync_status` TEXT NOT NULL, `server_tracking_id` TEXT,
                `created_at_epoch_ms` INTEGER NOT NULL,
                `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`client_uuid`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_grievance_local_tenant_id_created_at_epoch_ms` " +
                "ON `grievance_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
    }

    private fun createV10HubTables(v10: SQLiteDatabase) {
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_cursor` (
                `tenant_id` TEXT NOT NULL, `resource` TEXT NOT NULL, `cursor` TEXT,
                `last_fetched_at_epoch_ms` INTEGER, `last_sync_error` TEXT,
                PRIMARY KEY(`tenant_id`, `resource`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_notice` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `category` TEXT NOT NULL,
                `title` TEXT NOT NULL, `body` TEXT NOT NULL, `audio_asset_id` TEXT,
                `publish_at_iso` TEXT NOT NULL, `expires_at_iso` TEXT, `updated_at_iso` TEXT NOT NULL,
                `tombstoned` INTEGER NOT NULL, `fetched_at_epoch_ms` INTEGER NOT NULL,
                `expires_at_epoch_ms` INTEGER, `local_audio_path` TEXT, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_notice_tenant_id_tombstoned_updated_at_iso` " +
                "ON `cached_notice` (`tenant_id`, `tombstoned`, `updated_at_iso`)",
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_directory` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `name` TEXT NOT NULL,
                `role_type` TEXT NOT NULL, `contact` TEXT NOT NULL, `latitude` REAL,
                `longitude` REAL, `updated_at_iso` TEXT NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_directory_tenant_id_role_type_name` " +
                "ON `cached_directory` (`tenant_id`, `role_type`, `name`)",
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_work` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `title` TEXT NOT NULL,
                `status` TEXT NOT NULL, `budget_text` TEXT NOT NULL, `latitude` REAL,
                `longitude` REAL, `updated_at_iso` TEXT NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_work_tenant_id_updated_at_iso` " +
                "ON `cached_work` (`tenant_id`, `updated_at_iso`)",
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_feed` (
                `tenant_id` TEXT NOT NULL, `source_type` TEXT NOT NULL, `payload_json` TEXT NOT NULL,
                `fetched_at_iso` TEXT NOT NULL, `expires_at_iso` TEXT, `stale` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`tenant_id`, `source_type`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_scheme` (
                `id` TEXT NOT NULL, `title` TEXT NOT NULL, `source_url` TEXT NOT NULL,
                `publisher` TEXT NOT NULL, `language` TEXT NOT NULL, `sector` TEXT NOT NULL,
                `verified_at_iso` TEXT, `status` TEXT NOT NULL, `updated_at_iso` TEXT NOT NULL,
                `tombstoned` INTEGER NOT NULL, `fetched_at_epoch_ms` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_scheme_tombstoned_updated_at_iso` " +
                "ON `cached_scheme` (`tombstoned`, `updated_at_iso`)",
        )
    }

    private fun createV10InspectionTables(v10: SQLiteDatabase) {
        v10.execSQL(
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
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_inspection_task_local_tenant_id_assignee_id_updated_at_iso` " +
                "ON `inspection_task_local` (`tenant_id`, `assignee_id`, `updated_at_iso`)",
        )
        v10.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `inspection_report_local` (
                `client_uuid` TEXT NOT NULL, `task_id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `author_id` TEXT NOT NULL, `notes` TEXT NOT NULL,
                `local_evidence_paths_json` TEXT NOT NULL, `evidence_asset_ids_json` TEXT NOT NULL,
                `checklist_completed_json` TEXT NOT NULL, `latitude` REAL, `longitude` REAL,
                `mark_completed` INTEGER NOT NULL, `sync_status` TEXT NOT NULL,
                `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`client_uuid`)
            )
            """.trimIndent(),
        )
        v10.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_inspection_report_local_task_id_created_at_epoch_ms` " +
                "ON `inspection_report_local` (`task_id`, `created_at_epoch_ms`)",
        )
    }
}
