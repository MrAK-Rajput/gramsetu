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

private val Context.keyStoreDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gramsetu_keystore_vault",
)

/**
 * Generates and persists a random 256-bit SQLCipher passphrase wrapped with Android Keystore
 * AES-GCM when running on Android devices (failing closed outside debug/test runtimes).
 */
@Singleton
class DatabaseKeyManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private object Keys {
            val WRAPPED_DB_KEY = stringPreferencesKey("wrapped_db_key_v1")
        }

        suspend fun getOrCreatePassphrase(): ByteArray {
            val allowTestFallback = KeystoreAesGcmCipher.isDebugOrTestRuntime(context)
            val prefs = context.keyStoreDataStore.data.first()
            val stored = prefs[Keys.WRAPPED_DB_KEY]
            if (stored != null) {
                return KeystoreAesGcmCipher.decrypt(stored, KEY_ALIAS, allowTestFallback)
            }
            val rawKey = KeystoreAesGcmCipher.randomKey256()
            val encoded = KeystoreAesGcmCipher.encrypt(rawKey, KEY_ALIAS, allowTestFallback)
            context.keyStoreDataStore.edit { mutable ->
                mutable[Keys.WRAPPED_DB_KEY] = encoded
            }
            return rawKey
        }

        private companion object {
            const val KEY_ALIAS = "gramsetu_room_db_key_v1"
        }
    }
