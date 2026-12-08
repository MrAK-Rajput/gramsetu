package com.gramsetu.core.data.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val Context.tokenDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gramsetu_profile_tokens",
)

data class StoredTokens(val accessToken: String, val refreshToken: String?)

/**
 * Stores per-profile JWT tokens isolated by profile ID for shared-device switching (ADR-0008).
 */
@Singleton
class EncryptedTokenStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        suspend fun saveTokens(
            profileId: String,
            accessToken: String,
            refreshToken: String?,
        ) {
            context.tokenDataStore.edit { prefs ->
                prefs[accessKey(profileId)] = accessToken
                if (refreshToken != null) {
                    prefs[refreshKey(profileId)] = refreshToken
                } else {
                    prefs.remove(refreshKey(profileId))
                }
            }
        }

        suspend fun getTokens(profileId: String): StoredTokens? {
            val prefs = context.tokenDataStore.data.first()
            val access = prefs[accessKey(profileId)] ?: return null
            val refresh = prefs[refreshKey(profileId)]
            return StoredTokens(accessToken = access, refreshToken = refresh)
        }

        suspend fun clearTokens(profileId: String) {
            context.tokenDataStore.edit { prefs ->
                prefs.remove(accessKey(profileId))
                prefs.remove(refreshKey(profileId))
            }
        }

        private fun accessKey(profileId: String) = stringPreferencesKey("access_$profileId")

        private fun refreshKey(profileId: String) = stringPreferencesKey("refresh_$profileId")
    }
