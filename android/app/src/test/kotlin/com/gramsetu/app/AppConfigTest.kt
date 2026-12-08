package com.gramsetu.app

import org.junit.Assert.assertTrue
import org.junit.Test

class AppConfigTest {
    @Test
    fun `api base url is configured`() {
        assertTrue(BuildConfig.API_BASE_URL.startsWith("http"))
    }
}
