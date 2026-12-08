package com.gramsetu.core.ui.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.model.LanguageCode
import java.util.Locale

/**
 * On-device Android TextToSpeech adapter with graceful no-op fallback if TTS engine is unavailable.
 */
class AndroidTextToSpeechPlayer(context: Context) : AudioPromptPlayer {
    private var isReady = false
    private var pendingText: String? = null
    private var pendingLanguage: LanguageCode? = null

    private val tts: TextToSpeech? =
        runCatching {
            TextToSpeech(context.applicationContext) { status ->
                isReady = status == TextToSpeech.SUCCESS
                if (isReady) {
                    val text = pendingText
                    val lang = pendingLanguage
                    if (text != null && lang != null) {
                        pendingText = null
                        pendingLanguage = null
                        speak(text, lang)
                    }
                }
            }
        }.getOrNull()

    override fun speak(
        text: String,
        language: LanguageCode,
    ) {
        val engine = tts ?: return
        if (!isReady) {
            pendingText = text
            pendingLanguage = language
            return
        }
        val locale =
            when (language) {
                LanguageCode.HINDI -> Locale.forLanguageTag("hi-IN")
                LanguageCode.ENGLISH -> Locale.ENGLISH
            }
        engine.language = locale
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "gramsetu-prompt")
    }

    override fun stop() {
        tts?.stop()
    }
}
