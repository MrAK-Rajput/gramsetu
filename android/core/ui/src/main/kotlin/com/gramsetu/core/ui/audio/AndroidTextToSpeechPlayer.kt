package com.gramsetu.core.ui.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.model.LanguageCode
import java.util.Locale

/**
 * Thread-safe on-device Android TextToSpeech adapter with utterance completion notification.
 */
class AndroidTextToSpeechPlayer(context: Context) : AudioPromptPlayer {
    private val stateLock = Any()
    private var isReady = false
    private var pendingText: String? = null
    private var pendingLanguage: LanguageCode? = null
    private var activeCallback: (() -> Unit)? = null

    private val tts: TextToSpeech? =
        runCatching {
            TextToSpeech(context.applicationContext) { status ->
                val toSpeak: Triple<String, LanguageCode, (() -> Unit)?>? =
                    synchronized(stateLock) {
                        isReady = status == TextToSpeech.SUCCESS
                        if (isReady && pendingText != null && pendingLanguage != null) {
                            Triple(pendingText!!, pendingLanguage!!, activeCallback).also {
                                pendingText = null
                                pendingLanguage = null
                            }
                        } else {
                            null
                        }
                    }
                if (toSpeak != null) {
                    dispatchSpeak(toSpeak.first, toSpeak.second, toSpeak.third)
                }
            }.apply {
                setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            fireAndClearCallback()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            fireAndClearCallback()
                        }
                    },
                )
            }
        }.getOrNull()

    override fun speak(
        text: String,
        language: LanguageCode,
    ) {
        speak(text = text, language = language, onComplete = {})
    }

    override fun speak(
        text: String,
        language: LanguageCode,
        onComplete: () -> Unit,
    ) {
        if (tts == null) {
            onComplete()
            return
        }
        val ready =
            synchronized(stateLock) {
                activeCallback = onComplete
                if (!isReady) {
                    pendingText = text
                    pendingLanguage = language
                    false
                } else {
                    true
                }
            }
        if (ready) {
            dispatchSpeak(text, language, onComplete)
        }
    }

    override fun stop() {
        synchronized(stateLock) {
            pendingText = null
            pendingLanguage = null
            activeCallback = null
        }
        runCatching { tts?.stop() }
    }

    private fun dispatchSpeak(
        text: String,
        language: LanguageCode,
        onComplete: (() -> Unit)?,
    ) {
        val engine =
            tts ?: run {
                onComplete?.invoke()
                return
            }
        val locale =
            when (language) {
                LanguageCode.HINDI -> Locale.forLanguageTag("hi-IN")
                LanguageCode.ENGLISH -> Locale.ENGLISH
            }
        val availability = engine.isLanguageAvailable(locale)
        if (availability == TextToSpeech.LANG_MISSING_DATA || availability == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.language = Locale.ENGLISH
        } else {
            engine.language = locale
        }
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
        if (result == TextToSpeech.ERROR) {
            fireAndClearCallback()
        }
    }

    private fun fireAndClearCallback() {
        val cb =
            synchronized(stateLock) {
                activeCallback.also { activeCallback = null }
            }
        cb?.invoke()
    }

    private companion object {
        const val UTTERANCE_ID = "gramsetu-prompt"
    }
}
