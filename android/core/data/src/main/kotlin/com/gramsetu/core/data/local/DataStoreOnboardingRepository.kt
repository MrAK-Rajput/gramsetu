package com.gramsetu.core.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.repository.OnboardingRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.onboardingDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gramsetu_onboarding_prefs",
)

@Singleton
class DataStoreOnboardingRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : OnboardingRepository {
        private object Keys {
            val SELECTED_LANGUAGE = stringPreferencesKey("selected_language")
            val SELECTED_TENANT_ID = stringPreferencesKey("selected_tenant_id")
            val SELECTED_TENANT_NAME = stringPreferencesKey("selected_tenant_name")
        }

        override val preferences: Flow<OnboardingPreferences> =
            context.onboardingDataStore.data.map { prefs ->
                OnboardingPreferences(
                    selectedLanguage = LanguageCode.fromTag(prefs[Keys.SELECTED_LANGUAGE]),
                    selectedTenantId = prefs[Keys.SELECTED_TENANT_ID],
                    selectedTenantName = prefs[Keys.SELECTED_TENANT_NAME],
                )
            }

        override suspend fun setLanguage(language: LanguageCode) {
            context.onboardingDataStore.edit { prefs ->
                prefs[Keys.SELECTED_LANGUAGE] = language.tag
            }
        }

        override suspend fun setSelectedTenant(
            tenantId: String,
            tenantName: String,
        ) {
            context.onboardingDataStore.edit { prefs ->
                prefs[Keys.SELECTED_TENANT_ID] = tenantId
                prefs[Keys.SELECTED_TENANT_NAME] = tenantName
            }
        }
    }
