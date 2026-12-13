package com.gramsetu.core.data.security

import android.content.Context
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class KeystoreSecurityTest {
    @Test
    fun `encrypted token store wraps tokens and clears cleanly`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val store = EncryptedTokenStore(context)
            val secretAccess = "jwt-sensitive-access-payload-991"
            val secretRefresh = "jwt-sensitive-refresh-payload-882"

            store.saveTokens("p-1", secretAccess, secretRefresh)
            val loaded = store.getTokens("p-1")
            assertNotNull(loaded)
            assertEquals(secretAccess, loaded?.accessToken)
            assertEquals(secretRefresh, loaded?.refreshToken)

            val dsFile = File(context.filesDir, "datastore/gramsetu_profile_tokens.preferences_pb")
            if (dsFile.exists()) {
                val rawContent = dsFile.readText(Charsets.ISO_8859_1)
                assertFalse(rawContent.contains(secretAccess))
                assertFalse(rawContent.contains(secretRefresh))
            }

            store.clearTokens("p-1")
            assertNull(store.getTokens("p-1"))
            assertNotNull(stringPreferencesKey("access_p-1"))
        }

    @Test(expected = SecurityException::class)
    fun `cipher fails closed when keystore unavailable and non-debug fallback disabled`() {
        KeystoreAesGcmCipher.encrypt(
            rawBytes = "secret".encodeToByteArray(),
            keyAlias = "gramsetu_test_key",
            allowUnwrappedTestFallback = false,
        )
    }

    @Test(expected = SecurityException::class)
    fun `cipher rejects raw encoded payload when non-debug fallback disabled`() {
        KeystoreAesGcmCipher.decrypt(
            encoded = "raw:c2VjcmV0",
            keyAlias = "gramsetu_test_key",
            allowUnwrappedTestFallback = false,
        )
    }
}
