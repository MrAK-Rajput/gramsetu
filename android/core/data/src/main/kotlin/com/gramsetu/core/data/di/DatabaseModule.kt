package com.gramsetu.core.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.gramsetu.core.data.local.db.ConsentDao
import com.gramsetu.core.data.local.db.DeltaSyncDao
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.HubDao
import com.gramsetu.core.data.local.db.OutboxDao
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.security.DatabaseKeyManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        keyManager: DatabaseKeyManager,
    ): GramSetuDatabase {
        System.loadLibrary("sqlcipher")
        val passphrase = runBlocking { keyManager.getOrCreatePassphrase() }
        val factory = SupportOpenHelperFactory(passphrase)
        return Room.databaseBuilder(
            context,
            GramSetuDatabase::class.java,
            "gramsetu_encrypted.db",
        )
            .openHelperFactory(factory)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .let { with(GramSetuDatabase) { it.addAllMigrations() } }
            .build()
    }

    @Provides
    fun provideProfileDao(database: GramSetuDatabase): ProfileDao = database.profileDao()

    @Provides
    fun provideConsentDao(database: GramSetuDatabase): ConsentDao = database.consentDao()

    @Provides
    fun provideOutboxDao(database: GramSetuDatabase): OutboxDao = database.outboxDao()

    @Provides
    fun provideDeltaSyncDao(database: GramSetuDatabase): DeltaSyncDao = database.deltaSyncDao()

    @Provides
    fun provideHubDao(database: GramSetuDatabase): HubDao = database.hubDao()
}
