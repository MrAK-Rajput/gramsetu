package com.gramsetu.core.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.CaptureConsentInput
import com.gramsetu.core.domain.repository.RegisterResidentInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RoomMigrationAndConsentTest {
    @Test
    fun `migration 1 to 2 preserves v1 profiles and enables consent_local storage`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_1_2.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            // Create real v1 SQLite schema & row before Room opens at v2
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { legacyDb ->
                legacyDb.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `profiles` (
                        `id` TEXT NOT NULL,
                        `tenant_id` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `display_name` TEXT NOT NULL,
                        `pin_hash` TEXT NOT NULL,
                        `pin_salt` TEXT NOT NULL,
                        `language` TEXT NOT NULL,
                        `ward` TEXT,
                        `role` TEXT NOT NULL,
                        `failed_pin_attempts` INTEGER NOT NULL,
                        `locked_until_epoch_ms` INTEGER,
                        `is_active_session` INTEGER NOT NULL,
                        `created_at_epoch_ms` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                legacyDb.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                        "ON `profiles` (`tenant_id`, `username`)",
                )
                legacyDb.execSQL(
                    "INSERT INTO `profiles` VALUES (" +
                        "'p-v1', 'gp-1', 'v1user', 'Legacy User', 'h', 's', 'hi', NULL, 'resident', 0, NULL, 1, 100" +
                        ")",
                )
                legacyDb.version = 1
            }

            val migratedDb =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                val preserved = migratedDb.profileDao().getById("p-v1")
                assertNotNull(preserved)
                assertEquals("Legacy User", preserved?.displayName)

                val consentRepo = RoomConsentRepository(migratedDb.consentDao())
                val consent =
                    consentRepo.recordConsent(
                        CaptureConsentInput(
                            tenantId = "gp-1",
                            operatorId = "p-v1",
                            beneficiaryName = "Radha Devi",
                            purpose = "Grievance filing",
                            mode = ConsentMode.VOICE,
                            consentGranted = true,
                        ),
                    )
                assertEquals("p-v1", consent.operatorId)
                assertEquals("Radha Devi", consent.beneficiaryName)
                assertEquals(ConsentMode.VOICE, consent.mode)
                assertEquals(SyncStatus.SAVED_ON_DEVICE, consent.syncStatus)
                assertEquals(1, consentRepo.observeConsentsForTenant("gp-1").first().size)
            } finally {
                migratedDb.close()
                context.deleteDatabase(dbName)
            }
        }

    @Test
    fun `guest and sahayak session modes enforce capability boundaries`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db =
                Room.inMemoryDatabaseBuilder(context, GramSetuDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val profileRepo = RoomProfileRepository(db.profileDao())
                val sessionRepo = DataStoreSessionRepository(context, profileRepo)

                sessionRepo.enterGuestMode("gp-1", "Rampur GP")
                val guest = sessionRepo.sessionMode.first()
                assertTrue(guest is SessionMode.Guest)
                assertTrue(guest?.canBrowseHub == true)
                assertFalse(guest?.canFileGrievance == true)
                assertFalse(guest?.canUploadMedia == true)

                val reg =
                    profileRepo.registerResident(
                        RegisterResidentInput(
                            tenantId = "gp-1",
                            username = "sahayak1",
                            pin = "1234",
                            displayName = "Sahayak Ramesh",
                            language = LanguageCode.HINDI,
                            ward = null,
                        ),
                    )
                val operator =
                    (reg as com.gramsetu.core.domain.repository.RegisterProfileResult.Success).profile
                sessionRepo.startSahayakSession(
                    operator = operator,
                    beneficiaryId = "b-1",
                    beneficiaryName = "Geeta",
                    consentLogId = "c-1",
                )
                val assisted = sessionRepo.sessionMode.first()
                assertTrue(assisted is SessionMode.SahayakAssisted)
                assertTrue(assisted?.canFileGrievance == true)
                assertEquals("Geeta", (assisted as SessionMode.SahayakAssisted).beneficiaryName)

                sessionRepo.endAssistedOrGuestSession()
                assertTrue(sessionRepo.sessionMode.first() is SessionMode.Resident)
            } finally {
                db.close()
            }
        }
}
