package com.gramsetu.core.data.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.tokenDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gramsetu_profile_tokens",
)

data class StoredTokens(val accessToken: String, val refreshToken: String?)

/**
 * Encrypts per-profile JWT tokens with Android Keystore AES-GCM before storing in DataStore
 * for shared-device profile switching (ADR-0008, T-083).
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
            val allowTestFallback = KeystoreAesGcmCipher.isDebugOrTestRuntime(context)
            val encryptedAccess =
                KeystoreAesGcmCipher.encrypt(
                    accessToken.encodeToByteArray(),
                    TOKEN_KEY_ALIAS,
                    allowTestFallback,
                )
            val encryptedRefresh =
                refreshToken?.let {
                    KeystoreAesGcmCipher.encrypt(
                        it.encodeToByteArray(),
                        TOKEN_KEY_ALIAS,
                        allowTestFallback,
                    )
                }
            context.tokenDataStore.edit { prefs ->
                prefs[accessKey(profileId)] = encryptedAccess
                if (encryptedRefresh != null) {
                    prefs[refreshKey(profileId)] = encryptedRefresh
                } else {
                    prefs.remove(refreshKey(profileId))
                }
            }
        }

        suspend fun getTokens(profileId: String): StoredTokens? {
            val allowTestFallback = KeystoreAesGcmCipher.isDebugOrTestRuntime(context)
            val prefs = context.tokenDataStore.data.first()
            val storedAccess = prefs[accessKey(profileId)] ?: return null
            val access =
                KeystoreAesGcmCipher.decrypt(storedAccess, TOKEN_KEY_ALIAS, allowTestFallback)
                    .decodeToString()
            val refresh =
                prefs[refreshKey(profileId)]?.let { encoded ->
                    KeystoreAesGcmCipher.decrypt(encoded, TOKEN_KEY_ALIAS, allowTestFallback)
                        .decodeToString()
                }
            return StoredTokens(accessToken = access, refreshToken = refresh)
        }

        suspend fun clearTokens(profileId: String) {
            context.tokenDataStore.edit { prefs ->
                prefs.remove(accessKey(profileId))
                prefs.remove(refreshKey(profileId))
            }
        }

        fun observeHasTokens(profileId: String): Flow<Boolean> =
            context.tokenDataStore.data.map { prefs -> prefs[accessKey(profileId)] != null }

        suspend fun hasTokens(profileId: String): Boolean {
            return context.tokenDataStore.data.first()[accessKey(profileId)] != null
        }

        private fun accessKey(profileId: String) = stringPreferencesKey("access_$profileId")

        private fun refreshKey(profileId: String) = stringPreferencesKey("refresh_$profileId")

        private companion object {
            const val TOKEN_KEY_ALIAS = "gramsetu_profile_token_key_v1"
        }
    }
