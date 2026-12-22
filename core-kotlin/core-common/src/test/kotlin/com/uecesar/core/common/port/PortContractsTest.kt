package com.uecesar.core.common.port

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class PortContractsTest {

    @Test
    fun `clock deriva nowEpochMs y todayIso en UTC desde nowUtc`() {
        val instant = Instant.parse("2026-12-20T23:59:59Z")
        val clock = Clock { instant }

        assertEquals(instant, clock.nowUtc())
        assertEquals(instant.toEpochMilli(), clock.nowEpochMs())
        assertEquals("2026-12-20", clock.todayIso())
    }

    @Test
    fun `hashService codifica sha256HexText como UTF-8 antes de delegar a sha256Hex`() {
        var receivedBytes: ByteArray? = null
        val hashService = HashService { bytes ->
            receivedBytes = bytes
            "0".repeat(64)
        }

        val result = hashService.sha256HexText("perú")

        assertEquals("0".repeat(64), result)
        assertContentEquals("perú".toByteArray(Charsets.UTF_8), receivedBytes)
    }
}
