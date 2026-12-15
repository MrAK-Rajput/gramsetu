package com.gramsetu.feature.assistant

import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.audio.DeviceSpeechCapabilities
import com.gramsetu.core.domain.audio.HardwareSpeechTier
import com.gramsetu.core.domain.audio.SpeechPackState
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode

data class AssistantUiState(
    val language: LanguageCode = LanguageCode.HINDI,
    val sessionMode: SessionMode? = null,
    val capabilities: DeviceSpeechCapabilities =
        DeviceSpeechCapabilities(
            totalRamMb = 0L,
            tier = HardwareSpeechTier.CLOUD_RECORDED_AUDIO_FALLBACK,
            packState = SpeechPackState.NOT_INSTALLED,
            supportsOnDeviceAsr = false,
        ),
    val queryInput: String = "",
    val isLoading: Boolean = false,
    val isSpeakingAnswer: Boolean = false,
    val answerResult: AssistantAnswerResult? = null,
    val voiceStatusNote: String? = null,
)

data class AssistantActions(
    val onBack: () -> Unit,
    val onEndAssistedOrGuest: () -> Unit,
    val onQueryChange: (String) -> Unit,
    val onSubmitQuery: () -> Unit,
    val onSelectQuickPrompt: (String) -> Unit,
    val onPushToTalkAudio: (ByteArray) -> Unit,
    val onSpeakAnswer: () -> Unit,
    val onOpenGrievance: () -> Unit,
    val onSetVoiceStatus: (String?) -> Unit = {},
)
