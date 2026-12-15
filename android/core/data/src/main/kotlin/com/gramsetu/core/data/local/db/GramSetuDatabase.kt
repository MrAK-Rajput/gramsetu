package com.gramsetu.core.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProfileEntity::class,
        ConsentLocalEntity::class,
        OutboxEntity::class,
        GrievanceLocalEntity::class,
        SyncCursorEntity::class,
        CachedNoticeEntity::class,
        CachedDirectoryEntity::class,
        CachedWorkEntity::class,
        CachedFeedEntity::class,
        CachedSchemeEntity::class,
        InspectionTaskLocalEntity::class,
        InspectionReportLocalEntity::class,
    ],
    version = 11,
    exportSchema = true,
)
abstract class GramSetuDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao

    abstract fun consentDao(): ConsentDao

    abstract fun outboxDao(): OutboxDao

    abstract fun deltaSyncDao(): DeltaSyncDao

    abstract fun hubDao(): HubDao

    abstract fun inspectionDao(): InspectionDao

    companion object {
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `consent_local` (
                            `id` TEXT NOT NULL,
                            `tenant_id` TEXT NOT NULL,
                            `user_id` TEXT,
                            `beneficiary_id` TEXT NOT NULL,
                            `beneficiary_name` TEXT NOT NULL,
                            `operator_id` TEXT,
                            `purpose` TEXT NOT NULL,
                            `mode` TEXT NOT NULL,
                            `consent_granted` INTEGER NOT NULL,
                            `sync_status` TEXT NOT NULL,
                            `created_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                            "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
                    )
                }
            }

        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `outbox` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `entity_type` TEXT NOT NULL,
                            `entity_uuid` TEXT NOT NULL,
                            `payload_json` TEXT NOT NULL,
                            `state` TEXT NOT NULL,
                            `attempts` INTEGER NOT NULL,
                            `next_retry_at_epoch_ms` INTEGER NOT NULL,
                            `last_error` TEXT,
                            `created_at_epoch_ms` INTEGER NOT NULL
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_entity_uuid` ON `outbox` (`entity_uuid`)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_outbox_state_next_retry_at_epoch_ms` " +
                            "ON `outbox` (`state`, `next_retry_at_epoch_ms`)",
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `grievance_local` (
                            `client_uuid` TEXT NOT NULL,
                            `tenant_id` TEXT NOT NULL,
                            `reporter_id` TEXT NOT NULL,
                            `operator_id` TEXT,
                            `consent_log_id` TEXT,
                            `channel` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `description` TEXT NOT NULL,
                            `media_asset_ids_json` TEXT NOT NULL,
                            `local_media_paths_json` TEXT NOT NULL,
                            `latitude` REAL,
                            `longitude` REAL,
                            `sync_status` TEXT NOT NULL,
                            `server_tracking_id` TEXT,
                            `created_at_epoch_ms` INTEGER NOT NULL,
                            `updated_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`client_uuid`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_grievance_local_tenant_id_created_at_epoch_ms` " +
                            "ON `grievance_local` (`tenant_id`, `created_at_epoch_ms`)",
                    )
                }
            }

        val MIGRATION_3_4: Migration =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `sync_cursor` (
                            `tenant_id` TEXT NOT NULL,
                            `resource` TEXT NOT NULL,
                            `cursor` TEXT,
                            `last_fetched_at_epoch_ms` INTEGER,
                            `last_sync_error` TEXT,
                            PRIMARY KEY(`tenant_id`, `resource`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cached_notice` (
                            `id` TEXT NOT NULL,
                            `tenant_id` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `title` TEXT NOT NULL,
                            `body` TEXT NOT NULL,
                            `audio_asset_id` TEXT,
                            `publish_at_iso` TEXT NOT NULL,
                            `expires_at_iso` TEXT,
                            `updated_at_iso` TEXT NOT NULL,
                            `tombstoned` INTEGER NOT NULL,
                            `fetched_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_cached_notice_tenant_id_tombstoned_updated_at_iso` " +
                            "ON `cached_notice` (`tenant_id`, `tombstoned`, `updated_at_iso`)",
                    )
                }
            }

        val MIGRATION_4_5: Migration =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `cached_notice` ADD COLUMN `expires_at_epoch_ms` INTEGER")
                    db.execSQL("ALTER TABLE `cached_notice` ADD COLUMN `local_audio_path` TEXT")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cached_directory` (
                            `id` TEXT NOT NULL,
                            `tenant_id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `role_type` TEXT NOT NULL,
                            `contact` TEXT NOT NULL,
                            `latitude` REAL,
                            `longitude` REAL,
                            `updated_at_iso` TEXT NOT NULL,
                            `fetched_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_cached_directory_tenant_id_role_type_name` " +
                            "ON `cached_directory` (`tenant_id`, `role_type`, `name`)",
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cached_work` (
                            `id` TEXT NOT NULL,
                            `tenant_id` TEXT NOT NULL,
                            `title` TEXT NOT NULL,
                            `status` TEXT NOT NULL,
                            `budget_text` TEXT NOT NULL,
                            `latitude` REAL,
                            `longitude` REAL,
                            `updated_at_iso` TEXT NOT NULL,
                            `fetched_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_cached_work_tenant_id_updated_at_iso` " +
                            "ON `cached_work` (`tenant_id`, `updated_at_iso`)",
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cached_feed` (
                            `tenant_id` TEXT NOT NULL,
                            `source_type` TEXT NOT NULL,
                            `payload_json` TEXT NOT NULL,
                            `fetched_at_iso` TEXT NOT NULL,
                            `expires_at_iso` TEXT,
                            `stale` INTEGER NOT NULL,
                            `fetched_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`tenant_id`, `source_type`)
                        )
                        """.trimIndent(),
                    )
                }
            }

        val MIGRATION_5_6: Migration =
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `inspection_task_local` (
                            `id` TEXT NOT NULL,
                            `tenant_id` TEXT NOT NULL,
                            `assignee_id` TEXT NOT NULL,
                            `title` TEXT NOT NULL,
                            `checklist_json` TEXT NOT NULL,
                            `completed_checklist_json` TEXT NOT NULL,
                            `latitude` REAL,
                            `longitude` REAL,
                            `status` TEXT NOT NULL,
                            `due_at_iso` TEXT,
                            `updated_at_iso` TEXT NOT NULL,
                            `fetched_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS " +
                            "`index_inspection_task_local_tenant_id_assignee_id_updated_at_iso` " +
                            "ON `inspection_task_local` (`tenant_id`, `assignee_id`, `updated_at_iso`)",
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `inspection_report_local` (
                            `client_uuid` TEXT NOT NULL,
                            `task_id` TEXT NOT NULL,
                            `tenant_id` TEXT NOT NULL,
                            `author_id` TEXT NOT NULL,
                            `notes` TEXT NOT NULL,
                            `local_evidence_paths_json` TEXT NOT NULL,
                            `evidence_asset_ids_json` TEXT NOT NULL,
                            `checklist_completed_json` TEXT NOT NULL,
                            `latitude` REAL,
                            `longitude` REAL,
                            `mark_completed` INTEGER NOT NULL,
                            `sync_status` TEXT NOT NULL,
                            `created_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`client_uuid`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_inspection_report_local_task_id_created_at_epoch_ms` " +
                            "ON `inspection_report_local` (`task_id`, `created_at_epoch_ms`)",
                    )
                }
            }

        val MIGRATION_6_7: Migration =
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cached_scheme` (
                            `id` TEXT NOT NULL,
                            `title` TEXT NOT NULL,
                            `source_url` TEXT NOT NULL,
                            `publisher` TEXT NOT NULL,
                            `language` TEXT NOT NULL,
                            `sector` TEXT NOT NULL,
                            `verified_at_iso` TEXT,
                            `status` TEXT NOT NULL,
                            `updated_at_iso` TEXT NOT NULL,
                            `tombstoned` INTEGER NOT NULL,
                            `fetched_at_epoch_ms` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_cached_scheme_tombstoned_updated_at_iso` " +
                            "ON `cached_scheme` (`tombstoned`, `updated_at_iso`)",
                    )
                }
            }

        val MIGRATION_7_8: Migration =
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `profiles` ADD COLUMN `tenant_name` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `consent_local` ADD COLUMN `server_consent_id` TEXT")
                    db.execSQL("ALTER TABLE `consent_local` ADD COLUMN `withdrawn_at_epoch_ms` INTEGER")
                }
            }

        val MIGRATION_8_9: Migration =
            object : Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `profiles` ADD COLUMN `sync_linked` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `outbox` ADD COLUMN `owner_profile_id` TEXT NOT NULL DEFAULT ''")
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_outbox_owner_profile_id_state` " +
                            "ON `outbox` (`owner_profile_id`, `state`)",
                    )
                    db.execSQL(
                        "UPDATE `outbox` SET `owner_profile_id` = (" +
                            "SELECT `reporter_id` FROM `grievance_local` " +
                            "WHERE `grievance_local`.`client_uuid` = `outbox`.`entity_uuid` LIMIT 1" +
                            ") WHERE `entity_type` = 'grievance' AND EXISTS (" +
                            "SELECT 1 FROM `grievance_local` " +
                            "WHERE `grievance_local`.`client_uuid` = `outbox`.`entity_uuid`" +
                            ")",
                    )
                    db.execSQL(
                        "UPDATE `outbox` SET `owner_profile_id` = COALESCE((" +
                            "SELECT `user_id` FROM `consent_local` " +
                            "WHERE `consent_local`.`id` = `outbox`.`entity_uuid` LIMIT 1" +
                            "), '') WHERE `entity_type` = 'consent' AND EXISTS (" +
                            "SELECT 1 FROM `consent_local` WHERE `consent_local`.`id` = `outbox`.`entity_uuid`" +
                            ")",
                    )
                    db.execSQL(
                        "UPDATE `outbox` SET `owner_profile_id` = (" +
                            "SELECT `author_id` FROM `inspection_report_local` " +
                            "WHERE `inspection_report_local`.`client_uuid` = `outbox`.`entity_uuid` LIMIT 1" +
                            ") WHERE `entity_type` = 'inspection_report' AND EXISTS (" +
                            "SELECT 1 FROM `inspection_report_local` " +
                            "WHERE `inspection_report_local`.`client_uuid` = `outbox`.`entity_uuid`" +
                            ")",
                    )
                }
            }

        val MIGRATION_9_10: Migration =
            object : Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `grievance_local` ADD COLUMN `location_label` TEXT")
                }
            }

        val MIGRATION_10_11: Migration =
            object : Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `cached_notice` ADD COLUMN `title_hi` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `cached_notice` ADD COLUMN `body_hi` TEXT NOT NULL DEFAULT ''")
                }
            }

        fun <T : RoomDatabase> RoomDatabase.Builder<T>.addAllMigrations(): RoomDatabase.Builder<T> =
            addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
            )
    }
}
