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
    ],
    version = 4,
    exportSchema = true,
)
abstract class GramSetuDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao

    abstract fun consentDao(): ConsentDao

    abstract fun outboxDao(): OutboxDao

    abstract fun deltaSyncDao(): DeltaSyncDao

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

        fun <T : RoomDatabase> RoomDatabase.Builder<T>.addAllMigrations(): RoomDatabase.Builder<T> =
            addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
    }
}
