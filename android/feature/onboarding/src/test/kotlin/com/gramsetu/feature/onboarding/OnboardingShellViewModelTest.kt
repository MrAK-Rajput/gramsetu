package com.gramsetu.feature.onboarding

import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.repository.OnboardingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

private class FakeOnboardingRepository : OnboardingRepository {
    private val state = MutableStateFlow(OnboardingPreferences())
    override val preferences: Flow<OnboardingPreferences> = state

    override suspend fun setLanguage(language: LanguageCode) {
        state.value = state.value.copy(selectedLanguage = language)
    }

    override suspend fun setSelectedTenant(
        tenantId: String,
        tenantName: String,
    ) {
        state.value = state.value.copy(selectedTenantId = tenantId, selectedTenantName = tenantName)
    }
}

private class RecordingAudioPlayer : AudioPromptPlayer {
    val spoken = mutableListOf<Pair<String, LanguageCode>>()

    override fun speak(
        text: String,
        language: LanguageCode,
    ) {
        spoken.add(text to language)
    }

    override fun stop() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingShellViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `selectLanguage persists choice and speaks audio prompt`() =
        runTest {
            val repo = FakeOnboardingRepository()
            val audio = RecordingAudioPlayer()
            val vm = LanguageOnboardingViewModel(repo, audio)

            val job = backgroundScope.launch(dispatcher) { vm.uiState.collect() }
            assertNull(vm.uiState.value.selectedLanguage)

            vm.selectLanguage(LanguageCode.HINDI, "हिन्दी चुनी गई")
            assertEquals(LanguageCode.HINDI, vm.uiState.value.selectedLanguage)
            assertEquals(listOf("हिन्दी चुनी गई" to LanguageCode.HINDI), audio.spoken)
            job.cancel()
        }
}
