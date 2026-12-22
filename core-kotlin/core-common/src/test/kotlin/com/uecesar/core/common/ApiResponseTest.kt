package com.uecesar.core.common

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiResponseTest {

    @Serializable
    private data class SamplePayload(val id: String, val active: Boolean)

    @Test
    fun `success serializa timestamp ISO UTC, status, message y data`() {
        val fixedTimestamp = Instant.parse("2026-12-20T17:00:00Z")
        val response = ApiResponse.success(
            message = "Operación exitosa",
            data = SamplePayload(id = "019485a2-7c3b-7e10-8a1b-4f9e2d1c3b5a", active = true),
            timestamp = fixedTimestamp,
        )

        val json = ApiResponse.defaultJson.encodeToString(response)

        assertTrue(json.contains(""""timestamp":"2026-12-20T17:00:00Z""""))
        assertTrue(json.contains(""""status":200"""))
        assertTrue(json.contains(""""message":"Operación exitosa""""))
        assertTrue(json.contains(""""data":{"id":"019485a2-7c3b-7e10-8a1b-4f9e2d1c3b5a","active":true}"""))

        val decoded = ApiResponse.defaultJson.decodeFromString<ApiResponse<SamplePayload>>(json)
        assertEquals(response, decoded)
    }

    @Test
    fun `error omite el campo data en JSON cuando es nulo`() {
        val fixedTimestamp = Instant.parse("2026-12-20T17:00:00Z")
        val response = ApiResponse.error<Unit>(
            status = 404,
            message = "Recurso no encontrado",
            timestamp = fixedTimestamp,
        )

        val json = ApiResponse.defaultJson.encodeToString(response)

        assertTrue(json.contains(""""timestamp":"2026-12-20T17:00:00Z""""))
        assertTrue(json.contains(""""status":404"""))
        assertTrue(json.contains(""""message":"Recurso no encontrado""""))
        assertFalse(json.contains(""""data""""))
    }

    @Test
    fun `valida rango de codigo HTTP y mensaje no vacio`() {
        assertFailsWith<IllegalArgumentException> {
            ApiResponse.error<Unit>(status = 99, message = "Inválido")
        }
        assertFailsWith<IllegalArgumentException> {
            ApiResponse.error<Unit>(status = 400, message = "   ")
        }
    }
}
