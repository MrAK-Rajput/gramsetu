package com.gramsetu.core.domain.model

/**
 * Supported MVP languages per ADR-0007 (Hindi and English; extensible via config).
 */
enum class LanguageCode(val tag: String, val nativeLabel: String, val englishLabel: String) {
    HINDI(tag = "hi", nativeLabel = "हिन्दी", englishLabel = "Hindi"),
    ENGLISH(tag = "en", nativeLabel = "English", englishLabel = "English"),
    ;

    companion object {
        fun fromTag(tag: String?): LanguageCode? = entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) }
    }
}
