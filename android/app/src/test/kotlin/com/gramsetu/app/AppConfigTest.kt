package com.gramsetu.app

import org.junit.Assert.assertTrue
import org.junit.Test

class AppConfigTest {
    @Test
    fun `api base url uses https outside debug builds`() {
        assertTrue(BuildConfig.API_BASE_URL.startsWith("http"))
        if (!BuildConfig.DEBUG) {
            assertTrue(BuildConfig.API_BASE_URL.startsWith("https://"))
        }
    }
}
