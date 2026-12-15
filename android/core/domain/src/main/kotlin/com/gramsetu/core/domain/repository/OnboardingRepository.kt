package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.model.TenantBoundingBox
import kotlinx.coroutines.flow.Flow

/**
 * Persists first-run language and Gram Panchayat selection locally via DataStore.
 */
interface OnboardingRepository {
    val preferences: Flow<OnboardingPreferences>

    suspend fun setLanguage(language: LanguageCode)

    suspend fun setSelectedTenant(
        tenantId: String,
        tenantName: String,
    )

    suspend fun setSelectedTenantWithBbox(
        tenantId: String,
        tenantName: String,
        bbox: TenantBoundingBox? = null,
    ) {
        setSelectedTenant(tenantId, tenantName)
    }
}
