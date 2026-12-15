package com.gramsetu.core.data.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Slow-KDF PIN hashing (PBKDF2WithHmacSHA256) for local shared-device profile switching.
 */
object PinHasher {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private val secureRandom = SecureRandom()

    data class HashedPin(val hashBase64: String, val saltBase64: String)

    fun isValidPinFormat(pin: String): Boolean = pin.length in 4..6 && pin.all { it.isDigit() }

    fun hash(pin: String): HashedPin {
        require(isValidPinFormat(pin)) { "PIN must be 4 to 6 digits." }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val derived = derive(pin, salt)
        return HashedPin(
            hashBase64 = Base64.getEncoder().encodeToString(derived),
            saltBase64 = Base64.getEncoder().encodeToString(salt),
        )
    }

    fun verify(
        pin: String,
        expectedHashBase64: String,
        saltBase64: String,
    ): Boolean {
        if (!isValidPinFormat(pin)) return false
        val salt = Base64.getDecoder().decode(saltBase64)
        val expected = Base64.getDecoder().decode(expectedHashBase64)
        val actual = derive(pin, salt)
        return MessageDigest.isEqual(actual, expected)
    }

    private fun derive(
        pin: String,
        salt: ByteArray,
    ): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
    }
}
