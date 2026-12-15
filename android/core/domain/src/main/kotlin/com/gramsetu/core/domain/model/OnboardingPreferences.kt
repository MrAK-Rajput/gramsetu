package com.gramsetu.core.domain.model

data class OnboardingPreferences(
    val selectedLanguage: LanguageCode? = null,
    val selectedTenantId: String? = null,
    val selectedTenantName: String? = null,
    val selectedTenantBbox: TenantBoundingBox? = null,
)
