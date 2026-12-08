package com.gramsetu.core.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProfileEntity::class,
        ConsentLocalEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class GramSetuDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao

    abstract fun consentDao(): ConsentDao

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
    }
}
