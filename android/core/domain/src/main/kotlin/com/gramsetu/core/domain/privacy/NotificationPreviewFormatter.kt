package com.gramsetu.core.domain.privacy

import com.gramsetu.core.domain.model.LanguageCode

/**
 * Produces neutral lock-screen/shared-device notification text without PII or sensitive content
 * per `US-1.3` and `UI_GUIDELINES.md`.
 */
object NotificationPreviewFormatter {
    fun formatNeutralNoticePreview(language: LanguageCode = LanguageCode.ENGLISH): String {
        return when (language) {
            LanguageCode.HINDI -> "ग्रामसेतु: नई ग्राम सूचना उपलब्ध है। देखने के लिए ऐप खोलें।"
            LanguageCode.ENGLISH -> "GramSetu: New village notice available. Open app to view."
        }
    }

    fun formatNeutralGrievanceUpdatePreview(language: LanguageCode = LanguageCode.ENGLISH): String {
        return when (language) {
            LanguageCode.HINDI -> "ग्रामसेतु: आपके खाते में नया अपडेट है। देखने के लिए पिन दर्ज करें।"
            LanguageCode.ENGLISH -> "GramSetu: Status update for your account. Enter PIN to view."
        }
    }
}
