package com.gramsetu.core.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private val Context.keyStoreDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gramsetu_keystore_vault",
)

/**
 * Generates and persists a random 256-bit SQLCipher passphrase wrapped with Android Keystore
 * AES-GCM when running on Android devices.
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
            val prefs = context.keyStoreDataStore.data.first()
            val stored = prefs[Keys.WRAPPED_DB_KEY]
            if (stored != null) {
                return unwrapOrDecode(stored)
            }
            val rawKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val encoded = wrapOrEncode(rawKey)
            context.keyStoreDataStore.edit { mutable ->
                mutable[Keys.WRAPPED_DB_KEY] = encoded
            }
            return rawKey
        }

        private fun wrapOrEncode(rawKey: ByteArray): String {
            val secretKey = getOrCreateAesKey() ?: return "raw:" + Base64.getEncoder().encodeToString(rawKey)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(rawKey)
            val encoder = Base64.getEncoder()
            return "ks:${encoder.encodeToString(iv)}:${encoder.encodeToString(ciphertext)}"
        }

        private fun unwrapOrDecode(stored: String): ByteArray {
            if (stored.startsWith("raw:")) {
                return Base64.getDecoder().decode(stored.removePrefix("raw:"))
            }
            val parts = stored.removePrefix("ks:").split(":")
            require(parts.size == 2) { "Corrupted wrapped database key format." }
            val iv = Base64.getDecoder().decode(parts[0])
            val ciphertext = Base64.getDecoder().decode(parts[1])
            val secretKey = checkNotNull(getOrCreateAesKey()) { "Keystore key missing." }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            return cipher.doFinal(ciphertext)
        }

        private fun getOrCreateAesKey(): SecretKey? {
            return runCatching {
                val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
                if (existing != null) return@runCatching existing
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec =
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                generator.init(spec)
                generator.generateKey()
            }.getOrNull()
        }

        private companion object {
            const val ANDROID_KEYSTORE = "AndroidKeyStore"
            const val KEY_ALIAS = "gramsetu_room_db_key_v1"
            const val TRANSFORMATION = "AES/GCM/NoPadding"
        }
    }
