package com.gramsetu.core.ai

import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.audio.DeviceSpeechCapabilities
import com.gramsetu.core.domain.audio.SpeechCoordinator
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.ActiveBearerTokenProvider
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TieredSpeechCoordinator
    @Inject
    constructor(
        private val classifier: DeviceTierClassifier,
        private val onDeviceEngine: OnDeviceSpeechEngine,
        private val transcribeApi: AssistantTranscribeApi,
        private val tokenProvider: ActiveBearerTokenProvider,
        private val audioPromptPlayer: AudioPromptPlayer,
    ) : SpeechCoordinator {
        override suspend fun inspectCapabilities(language: LanguageCode): DeviceSpeechCapabilities {
            return classifier.inspect(language)
        }

        override suspend fun transcribeRecordedAudio(
            audioBytes: ByteArray,
            language: LanguageCode,
            mime: String,
        ): String? {
            if (audioBytes.isEmpty()) {
                return null
            }
            val caps = classifier.inspect(language)
            val localTranscript =
                if (caps.supportsOnDeviceAsr) {
                    onDeviceEngine.transcribeLocalPack(
                        packDir = classifier.packDirectoryFor(language),
                        audioBytes = audioBytes,
                        language = language,
                    )
                } else {
                    null
                }
            return localTranscript ?: transcribeViaCloud(audioBytes = audioBytes, language = language, mime = mime)
        }

        override fun speak(
            text: String,
            language: LanguageCode,
        ) {
            audioPromptPlayer.speak(text, language)
        }

        override fun stopSpeaking() {
            audioPromptPlayer.stop()
        }

        private suspend fun transcribeViaCloud(
            audioBytes: ByteArray,
            language: LanguageCode,
            mime: String,
        ): String? {
            val bearer = tokenProvider.getActiveBearerToken()
            val encoded = Base64.getEncoder().encodeToString(audioBytes)
            val response =
                if (bearer != null) {
                    try {
                        transcribeApi.transcribe(
                            bearerToken = bearer,
                            body =
                                AssistantTranscribeRequestDto(
                                    audioBase64 = encoded,
                                    language = language.tag,
                                    mime = mime,
                                ),
                        )
                    } catch (_: IOException) {
                        null
                    } catch (_: SerializationException) {
                        null
                    }
                } else {
                    null
                }
            return response?.body()?.takeIf { response.isSuccessful }?.text
        }
    }
