package com.gramsetu.core.data.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.domain.privacy.NotificationPreviewFormatter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PinHasherAndPrivacyTest {
    @Test
    fun `pbkdf2 hash verifies matching PIN and rejects wrong PIN`() {
        val hashed = PinHasher.hash("4821")
        assertNotEquals("4821", hashed.hashBase64)
        assertTrue(PinHasher.verify("4821", hashed.hashBase64, hashed.saltBase64))
        assertFalse(PinHasher.verify("0000", hashed.hashBase64, hashed.saltBase64))
        assertFalse(PinHasher.isValidPinFormat("12a4"))
    }

    @Test
    fun `database key manager persists 32-byte key and token store isolates profiles`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val keyManager = DatabaseKeyManager(context)
            val key1 = keyManager.getOrCreatePassphrase()
            val key2 = keyManager.getOrCreatePassphrase()
            assertEquals(32, key1.size)
            assertArrayEquals(key1, key2)

            val tokenStore = EncryptedTokenStore(context)
            tokenStore.saveTokens("p1", "access-1", "refresh-1")
            tokenStore.saveTokens("p2", "access-2", null)

            assertEquals("access-1", tokenStore.getTokens("p1")?.accessToken)
            assertEquals("access-2", tokenStore.getTokens("p2")?.accessToken)
            tokenStore.clearTokens("p1")
            assertEquals(null, tokenStore.getTokens("p1"))
            assertEquals("access-2", tokenStore.getTokens("p2")?.accessToken)
        }

    @Test
    fun `notification preview formatter never includes sensitive text`() {
        val notice = NotificationPreviewFormatter.formatNeutralNoticePreview()
        val grievance = NotificationPreviewFormatter.formatNeutralGrievanceUpdatePreview()
        assertFalse(notice.contains("complaint", ignoreCase = true))
        assertTrue(grievance.contains("PIN"))
    }
}
