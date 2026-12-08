package com.gramsetu.core.domain.audio

import com.gramsetu.core.domain.model.LanguageCode

/**
 * Speaks short UI prompts and read-back confirmations aloud in the selected language.
 */
interface AudioPromptPlayer {
    fun speak(
        text: String,
        language: LanguageCode,
    )

    fun stop()
}
