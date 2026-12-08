package com.gramsetu.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.ProfileSwitchResult
import com.gramsetu.core.domain.repository.RegisterProfileResult
import com.gramsetu.core.domain.repository.RegisterResidentInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProfileDaoAndRepoTest {
    private lateinit var database: GramSetuDatabase
    private lateinit var repository: RoomProfileRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room.inMemoryDatabaseBuilder(context, GramSetuDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        repository = RoomProfileRepository(database.profileDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `multi-profile registration, switching, lockout, and explicit logout work`() =
        runTest {
            val reg1 =
                repository.registerResident(
                    RegisterResidentInput(
                        tenantId = "gp-alpha",
                        username = "sita",
                        pin = "1234",
                        displayName = "Sita Devi",
                        language = LanguageCode.HINDI,
                        ward = "Ward 2",
                    ),
                )
            assertTrue(reg1 is RegisterProfileResult.Success)
            val sita = (reg1 as RegisterProfileResult.Success).profile
            assertEquals(sita.id, repository.activeProfile.first()?.id)

            // Duplicate username in same tenant rejected
            val dup =
                repository.registerResident(
                    RegisterResidentInput(
                        tenantId = "gp-alpha",
                        username = "SITA",
                        pin = "5678",
                        displayName = "Other Sita",
                        language = LanguageCode.HINDI,
                        ward = null,
                    ),
                )
            assertEquals(RegisterProfileResult.UsernameAlreadyExists, dup)

            // Second household member registers on same shared device
            val reg2 =
                repository.registerResident(
                    RegisterResidentInput(
                        tenantId = "gp-alpha",
                        username = "mohan",
                        pin = "9012",
                        displayName = "Mohan Kumar",
                        language = LanguageCode.ENGLISH,
                        ward = null,
                    ),
                )
            val mohan = (reg2 as RegisterProfileResult.Success).profile
            assertEquals(mohan.id, repository.activeProfile.first()?.id)
            assertEquals(2, repository.profiles.first().size)

            // Wrong PIN decrements remaining attempts and locks out at 5th attempt
            for (attempt in 1..4) {
                val res = repository.switchProfile(sita.id, "0000", nowEpochMs = 1_000L)
                assertEquals(ProfileSwitchResult.InvalidPin(5 - attempt), res)
            }
            val locked = repository.switchProfile(sita.id, "0000", nowEpochMs = 1_000L)
            assertTrue(locked is ProfileSwitchResult.LockedOut)

            // Even valid PIN is blocked during lockout window
            val stillLocked = repository.switchProfile(sita.id, "1234", nowEpochMs = 10_000L)
            assertTrue(stillLocked is ProfileSwitchResult.LockedOut)

            // After lockout expires, valid PIN unlocks Sita atomically
            val unlocked =
                repository.switchProfile(
                    sita.id,
                    "1234",
                    nowEpochMs = 1_000L + RoomProfileRepository.LOCKOUT_DURATION_MS + 1L,
                )
            assertTrue(unlocked is ProfileSwitchResult.Success)
            assertEquals(sita.id, repository.activeProfile.first()?.id)

            // Explicit logout clears active session
            repository.logout()
            assertNull(repository.activeProfile.first())
        }
}
