package com.gramsetu.core.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.model.TenantBoundingBox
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
            val BBOX_MIN_LAT = doublePreferencesKey("selected_tenant_bbox_min_lat")
            val BBOX_MAX_LAT = doublePreferencesKey("selected_tenant_bbox_max_lat")
            val BBOX_MIN_LON = doublePreferencesKey("selected_tenant_bbox_min_lon")
            val BBOX_MAX_LON = doublePreferencesKey("selected_tenant_bbox_max_lon")
        }

        override val preferences: Flow<OnboardingPreferences> =
            context.onboardingDataStore.data.map { prefs ->
                val minLat = prefs[Keys.BBOX_MIN_LAT]
                val maxLat = prefs[Keys.BBOX_MAX_LAT]
                val minLon = prefs[Keys.BBOX_MIN_LON]
                val maxLon = prefs[Keys.BBOX_MAX_LON]
                val bounds = listOfNotNull(minLat, maxLat, minLon, maxLon)
                val bbox =
                    if (bounds.size == 4) {
                        TenantBoundingBox(bounds[0], bounds[1], bounds[2], bounds[3])
                    } else {
                        null
                    }
                OnboardingPreferences(
                    selectedLanguage = LanguageCode.fromTag(prefs[Keys.SELECTED_LANGUAGE]),
                    selectedTenantId = prefs[Keys.SELECTED_TENANT_ID],
                    selectedTenantName = prefs[Keys.SELECTED_TENANT_NAME],
                    selectedTenantBbox = bbox,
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
            setSelectedTenantWithBbox(tenantId, tenantName, null)
        }

        override suspend fun setSelectedTenantWithBbox(
            tenantId: String,
            tenantName: String,
            bbox: TenantBoundingBox?,
        ) {
            context.onboardingDataStore.edit { prefs ->
                prefs[Keys.SELECTED_TENANT_ID] = tenantId
                prefs[Keys.SELECTED_TENANT_NAME] = tenantName
                if (bbox != null) {
                    prefs[Keys.BBOX_MIN_LAT] = bbox.minLat
                    prefs[Keys.BBOX_MAX_LAT] = bbox.maxLat
                    prefs[Keys.BBOX_MIN_LON] = bbox.minLon
                    prefs[Keys.BBOX_MAX_LON] = bbox.maxLon
                } else {
                    prefs.remove(Keys.BBOX_MIN_LAT)
                    prefs.remove(Keys.BBOX_MAX_LAT)
                    prefs.remove(Keys.BBOX_MIN_LON)
                    prefs.remove(Keys.BBOX_MAX_LON)
                }
            }
        }
    }
