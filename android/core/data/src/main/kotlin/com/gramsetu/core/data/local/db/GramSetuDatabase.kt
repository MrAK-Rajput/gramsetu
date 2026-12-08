package com.gramsetu.core.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ProfileEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class GramSetuDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
}
