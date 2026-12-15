package com.gramsetu.core.domain.sync

import java.security.SecureRandom
import java.util.UUID

/**
 * RFC 9562 UUIDv7 generator (48-bit millisecond timestamp + random bits) for client idempotency keys.
 */
object UuidV7 {
    private val random = SecureRandom()

    fun generate(nowEpochMs: Long = System.currentTimeMillis()): String {
        val randomBytes = ByteArray(10).also { random.nextBytes(it) }

        var msb = (nowEpochMs and 0xFFFFFFFFFFFFL) shl 16
        msb = msb or (0x7L shl 12)
        val randA = ((randomBytes[0].toInt() and 0x0F) shl 8) or (randomBytes[1].toInt() and 0xFF)
        msb = msb or randA.toLong()

        var lsb = 0L
        for (i in 2..9) {
            lsb = (lsb shl 8) or (randomBytes[i].toInt() and 0xFF).toLong()
        }
        lsb = (lsb and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE

        return UUID(msb, lsb).toString()
    }
}
