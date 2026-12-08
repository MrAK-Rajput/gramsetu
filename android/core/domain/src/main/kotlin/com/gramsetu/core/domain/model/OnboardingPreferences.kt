package com.gramsetu.core.domain.model

/**
 * Persisted onboarding selections (language-first + selected Gram Panchayat tenant).
 */
data class OnboardingPreferences(
    val selectedLanguage: LanguageCode? = null,
    val selectedTenantId: String? = null,
    val selectedTenantName: String? = null,
)
