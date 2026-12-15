package com.gramsetu.core.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.domain.model.LanguageCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DataStoreOnboardingRepositoryTest {
    @Test
    fun `persists language and selected tenant in DataStore`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val repo = DataStoreOnboardingRepository(context)

            val initial = repo.preferences.first()
            assertNull(initial.selectedLanguage)

            repo.setLanguage(LanguageCode.HINDI)
            repo.setSelectedTenant("gp-1", "Rampur GP")

            val updated = repo.preferences.first()
            assertEquals(LanguageCode.HINDI, updated.selectedLanguage)
            assertEquals("gp-1", updated.selectedTenantId)
            assertEquals("Rampur GP", updated.selectedTenantName)
        }
}
