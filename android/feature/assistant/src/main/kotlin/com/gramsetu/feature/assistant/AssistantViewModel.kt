package com.gramsetu.feature.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.audio.DeviceSpeechCapabilities
import com.gramsetu.core.domain.audio.HardwareSpeechTier
import com.gramsetu.core.domain.audio.SpeechCoordinator
import com.gramsetu.core.domain.audio.SpeechPackState
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.AssistantRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class AssistantDraftState(
    val capabilities: DeviceSpeechCapabilities =
        DeviceSpeechCapabilities(
            totalRamMb = 0L,
            tier = HardwareSpeechTier.CLOUD_RECORDED_AUDIO_FALLBACK,
            packState = SpeechPackState.NOT_INSTALLED,
            supportsOnDeviceAsr = false,
        ),
    val queryInput: String = "",
    val isLoading: Boolean = false,
    val answerResult: AssistantAnswerResult? = null,
    val voiceStatusNote: String? = null,
)

@HiltViewModel
class AssistantViewModel
    @Inject
    constructor(
        private val assistantRepository: AssistantRepository,
        private val speechCoordinator: SpeechCoordinator,
        onboardingRepository: OnboardingRepository,
        private val sessionRepository: SessionRepository,
    ) : ViewModel() {
        private val draft = MutableStateFlow(AssistantDraftState())

        val uiState: StateFlow<AssistantUiState> =
            combine(
                onboardingRepository.preferences,
                sessionRepository.sessionMode,
                draft,
            ) { prefs, mode, state ->
                AssistantUiState(
                    language = prefs.selectedLanguage ?: LanguageCode.HINDI,
                    sessionMode = mode,
                    capabilities = state.capabilities,
                    queryInput = state.queryInput,
                    isLoading = state.isLoading,
                    answerResult = state.answerResult,
                    voiceStatusNote = state.voiceStatusNote,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = AssistantUiState(),
            )

        init {
            refreshHardwareTier()
        }

        fun refreshHardwareTier() {
            viewModelScope.launch {
                val caps = speechCoordinator.inspectCapabilities(uiState.value.language)
                draft.value = draft.value.copy(capabilities = caps)
            }
        }

        fun updateQuery(text: String) {
            draft.value = draft.value.copy(queryInput = text, voiceStatusNote = null)
        }

        fun submitQuickPrompt(prompt: String) {
            draft.value = draft.value.copy(queryInput = prompt, voiceStatusNote = null)
            submitQuery()
        }

        fun submitQuery() {
            val cleaned = draft.value.queryInput.trim()
            if (cleaned.length < 2) {
                return
            }
            val lang = uiState.value.language
            viewModelScope.launch {
                draft.value = draft.value.copy(isLoading = true, voiceStatusNote = null)
                val result = assistantRepository.askAssistant(cleaned, lang)
                draft.value = draft.value.copy(isLoading = false, answerResult = result)
            }
        }

        fun submitRecordedAudio(audioBytes: ByteArray) {
            val lang = uiState.value.language
            viewModelScope.launch {
                draft.value = draft.value.copy(isLoading = true, voiceStatusNote = null)
                val transcript = speechCoordinator.transcribeRecordedAudio(audioBytes, lang)
                if (transcript.isNullOrBlank()) {
                    draft.value =
                        draft.value.copy(
                            isLoading = false,
                            voiceStatusNote =
                                "Speech transcription unavailable offline; type query or escalate.",
                        )
                } else {
                    draft.value = draft.value.copy(queryInput = transcript, isLoading = false)
                    val result = assistantRepository.askAssistant(transcript, lang)
                    draft.value = draft.value.copy(answerResult = result)
                }
            }
        }

        fun speakCurrentAnswer() {
            val answer = draft.value.answerResult?.answer ?: return
            speechCoordinator.speak(answer, uiState.value.language)
        }

        fun endAssistedOrGuestSession() {
            speechCoordinator.stopSpeaking()
            viewModelScope.launch {
                sessionRepository.endAssistedOrGuestSession()
            }
        }

        override fun onCleared() {
            speechCoordinator.stopSpeaking()
            super.onCleared()
        }
    }
