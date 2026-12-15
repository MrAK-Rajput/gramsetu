package com.gramsetu.core.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DomainModelsTest {
    @Test
    fun `language code resolves hi and en case-insensitively`() {
        assertEquals(LanguageCode.HINDI, LanguageCode.fromTag("HI"))
        assertEquals(LanguageCode.ENGLISH, LanguageCode.fromTag("en"))
        assertNull(LanguageCode.fromTag("unknown"))
    }

    @Test
    fun `user role maps canonical wire values`() {
        assertEquals(UserRole.GUEST, UserRole.fromWireValue("guest"))
        assertEquals(UserRole.SAHAYAK, UserRole.fromWireValue("sahayak"))
        assertEquals(UserRole.FIELD_WORKER, UserRole.fromWireValue("field_worker"))
        assertEquals(UserRole.RESIDENT, UserRole.fromWireValue("invalid"))
    }
}
