package com.gramsetu.core.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Shared Android Keystore AES-256-GCM envelope helper used for SQLCipher DB keys and JWT tokens.
 * Fails closed if Keystore is unavailable on non-debug Android builds.
 */
internal object KeystoreAesGcmCipher {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX_KEYSTORE = "ks:"
    private const val PREFIX_RAW_TEST = "raw:"
    private const val GCM_TAG_BITS = 128

    fun isDebugOrTestRuntime(context: Context): Boolean {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val isRobolectric = "robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
        return isDebuggable || isRobolectric
    }

    fun encrypt(
        rawBytes: ByteArray,
        keyAlias: String,
        allowUnwrappedTestFallback: Boolean,
    ): String {
        val secretKey = getOrCreateAesKey(keyAlias)
        if (secretKey == null) {
            if (!allowUnwrappedTestFallback) {
                throw SecurityException("Android Keystore unavailable; refusing unencrypted secret storage.")
            }
            return PREFIX_RAW_TEST + Base64.getEncoder().encodeToString(rawBytes)
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(rawBytes)
        val encoder = Base64.getEncoder()
        return "$PREFIX_KEYSTORE${encoder.encodeToString(iv)}:${encoder.encodeToString(ciphertext)}"
    }

    fun decrypt(
        encoded: String,
        keyAlias: String,
        allowUnwrappedTestFallback: Boolean,
    ): ByteArray {
        if (encoded.startsWith(PREFIX_RAW_TEST)) {
            if (!allowUnwrappedTestFallback) {
                throw SecurityException("Unwrapped raw secret rejected in non-debug build.")
            }
            return Base64.getDecoder().decode(encoded.removePrefix(PREFIX_RAW_TEST))
        }
        val parts = encoded.removePrefix(PREFIX_KEYSTORE).split(":")
        require(parts.size == 2) { "Corrupted wrapped secret format." }
        val iv = Base64.getDecoder().decode(parts[0])
        val ciphertext = Base64.getDecoder().decode(parts[1])
        val secretKey =
            getOrCreateAesKey(keyAlias)
                ?: throw SecurityException("Android Keystore key missing for alias $keyAlias.")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    fun randomKey256(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

    private fun getOrCreateAesKey(keyAlias: String): SecretKey? {
        return runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(keyAlias, null) as? SecretKey
            if (existing != null) {
                return@runCatching existing
            }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec =
                KeyGenParameterSpec.Builder(
                    keyAlias,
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
}
