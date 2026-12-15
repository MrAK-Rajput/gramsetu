package com.gramsetu.core.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class TenantDtoTest {
    @Test
    fun `deserializes tenant dto and maps to domain model`() {
        val json = Json { ignoreUnknownKeys = true }
        val payload =
            """
            {"id":"gp-1","name":"Rampur GP","district":"Sitapur","state":"UP","languages":["hi","en"],"extra":123}
            """.trimIndent()
        val domain = json.decodeFromString<TenantDto>(payload).toDomain()
        assertEquals("gp-1", domain.id)
        assertEquals("Rampur GP", domain.name)
        assertEquals(listOf("hi", "en"), domain.languages)
    }
}
