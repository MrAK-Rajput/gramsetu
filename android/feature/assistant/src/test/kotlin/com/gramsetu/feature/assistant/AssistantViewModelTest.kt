package com.gramsetu.feature.assistant

import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.assistant.AssistantCitation
import com.gramsetu.core.domain.assistant.AssistantEscalation
import com.gramsetu.core.domain.audio.DeviceSpeechCapabilities
import com.gramsetu.core.domain.audio.HardwareSpeechTier
import com.gramsetu.core.domain.audio.SpeechCoordinator
import com.gramsetu.core.domain.audio.SpeechPackState
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.repository.AssistantRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.SessionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `push to talk populates transcript fetches cited RAG answer and triggers TTS speak`() =
        runTest {
            val speech =
                FakeSpeechCoordinator(
                    caps =
                        DeviceSpeechCapabilities(
                            totalRamMb = 1_950L,
                            tier = HardwareSpeechTier.CLOUD_RECORDED_AUDIO_FALLBACK,
                            packState = SpeechPackState.NOT_INSTALLED,
                            supportsOnDeviceAsr = false,
                        ),
                    transcriptResult = "Handpump repair SLA?",
                )
            val repo = FakeAssistantRepository()
            val vm =
                AssistantViewModel(
                    assistantRepository = repo,
                    speechCoordinator = speech,
                    onboardingRepository = FakeAssistantOnboardingRepo(),
                    sessionRepository = FakeAssistantSessionRepo(),
                )
            val collectJob = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            assertEquals(1_950L, vm.uiState.value.capabilities.totalRamMb)

            vm.submitRecordedAudio(byteArrayOf(1, 2, 3))
            advanceUntilIdle()

            assertEquals("Handpump repair SLA?", vm.uiState.value.queryInput)
            val ans = vm.uiState.value.answerResult
            assertNotNull(ans)
            assertFalse(ans?.escalation?.needed ?: true)
            assertEquals(1, ans?.citations?.size)

            vm.speakCurrentAnswer()
            assertEquals(1, speech.spoken.size)

            // Unsafe prompt refuses and surfaces escalation
            vm.submitQuickPrompt("prescribe pesticide")
            advanceUntilIdle()
            assertNull(vm.uiState.value.answerResult?.answer)
            assertTrue(vm.uiState.value.answerResult?.escalation?.needed == true)
            collectJob.cancel()
        }

    @Test
    fun `offline speech transcription failure shows non-blocking guidance note`() =
        runTest {
            val speech =
                FakeSpeechCoordinator(
                    caps =
                        DeviceSpeechCapabilities(
                            totalRamMb = 3_900L,
                            tier = HardwareSpeechTier.ON_DEVICE_ELIGIBLE,
                            packState = SpeechPackState.READY,
                            supportsOnDeviceAsr = true,
                        ),
                    transcriptResult = null,
                )
            val vm =
                AssistantViewModel(
                    assistantRepository = FakeAssistantRepository(),
                    speechCoordinator = speech,
                    onboardingRepository = FakeAssistantOnboardingRepo(),
                    sessionRepository = FakeAssistantSessionRepo(),
                )
            val collectJob = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            vm.submitRecordedAudio(byteArrayOf(9, 8))
            advanceUntilIdle()

            assertNotNull(vm.uiState.value.voiceStatusNote)
            collectJob.cancel()
        }
}

private class FakeAssistantRepository : AssistantRepository {
    override suspend fun askAssistant(
        query: String,
        language: LanguageCode,
    ): AssistantAnswerResult {
        return if ("pesticide" in query.lowercase()) {
            AssistantAnswerResult(
                answer = null,
                language = language.tag,
                citations = emptyList(),
                confidence = 0.0,
                escalation =
                    AssistantEscalation(
                        needed = true,
                        reason = "GramSetu AI cannot recommend chemical pesticides.",
                        contact = "Gram Panchayat Sachiv",
                    ),
            )
        } else {
            AssistantAnswerResult(
                answer = "Minor handpump repairs target 72 hours.",
                language = language.tag,
                citations =
                    listOf(
                        AssistantCitation(
                            docId = "doc-1",
                            title = "JJM SOP",
                            url = "https://jaljeevanmission.gov.in/",
                            verifiedAt = "2026-12-01T10:00:00Z",
                            passageRef = "Sec 3.2",
                        ),
                    ),
                confidence = 0.91,
                escalation = AssistantEscalation(needed = false),
            )
        }
    }
}

private class FakeSpeechCoordinator(
    private val caps: DeviceSpeechCapabilities,
    private val transcriptResult: String?,
) : SpeechCoordinator {
    val spoken = mutableListOf<String>()

    override suspend fun inspectCapabilities(language: LanguageCode): DeviceSpeechCapabilities = caps

    override suspend fun transcribeRecordedAudio(
        audioBytes: ByteArray,
        language: LanguageCode,
        mime: String,
    ): String? = transcriptResult

    override fun speak(
        text: String,
        language: LanguageCode,
    ) {
        spoken.add(text)
    }

    override fun stopSpeaking() = Unit
}

private class FakeAssistantOnboardingRepo : OnboardingRepository {
    override val preferences: Flow<OnboardingPreferences> =
        MutableStateFlow(OnboardingPreferences(selectedLanguage = LanguageCode.ENGLISH))

    override suspend fun setLanguage(language: LanguageCode) = Unit

    override suspend fun setSelectedTenant(
        tenantId: String,
        tenantName: String,
    ) = Unit
}

private class FakeAssistantSessionRepo : SessionRepository {
    override val sessionMode: Flow<SessionMode?> =
        MutableStateFlow(SessionMode.Guest("gp-1", "Rampur GP"))

    override suspend fun enterGuestMode(
        tenantId: String,
        tenantName: String,
    ) = Unit

    override suspend fun startSahayakSession(
        operator: UserProfile,
        beneficiaryId: String,
        beneficiaryName: String,
        consentLogId: String,
    ) = Unit

    override suspend fun endAssistedOrGuestSession() = Unit
}
