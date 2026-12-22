package com.uecesar.core.common.testing

import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class TestDoublesTest {

    @Test
    fun `fixedClock mantiene y avanza el instante UTC de forma determinista`() {
        val initial = Instant.parse("2026-12-20T10:00:00Z")
        val clock = FixedClock(initial)

        assertEquals(initial, clock.nowUtc())
        assertEquals("2026-12-20", clock.todayIso())

        clock.advance(Duration.ofHours(14))
        assertEquals(Instant.parse("2026-12-21T00:00:00Z"), clock.nowUtc())
        assertEquals("2026-12-21", clock.todayIso())

        clock.advanceMillis(500L)
        assertEquals(initial.plus(Duration.ofHours(14)).plusMillis(500L).toEpochMilli(), clock.nowEpochMs())
    }

    @Test
    fun `sequentialIdGenerator emite UUIDv7 deterministas y ordenables`() {
        val generator = SequentialIdGenerator()

        val first = generator.newUuid()
        val second = generator.newUuid()

        assertEquals("00000000-0000-7000-8000-000000000001", first.toString())
        assertEquals("00000000-0000-7000-8000-000000000002", second.toString())
        assertEquals(7, first.version())
        assertEquals(2, first.variant())

        generator.reset()
        assertEquals(first, generator.newUuid())
    }

    @Test
    fun `fixedRandomProvider cicla valores validos y rechaza fuera de rango`() {
        val provider = FixedRandomProvider(0.1, 0.75)

        assertEquals(0.1, provider.nextDecimal01())
        assertEquals(0.75, provider.nextDecimal01())
        assertEquals(0.1, provider.nextDecimal01())

        provider.reset()
        assertEquals(0.1, provider.nextDecimal01())

        assertFailsWith<IllegalArgumentException> { FixedRandomProvider(1.0) }
        assertFailsWith<IllegalArgumentException> { FixedRandomProvider(-0.01) }
    }

    @Test
    fun `fakeQrCodeGenerator devuelve PNG valido, registra llamadas y respeta validaciones`() {
        val fake = FakeQrCodeGenerator()
        val ok = assertIs<Result.Ok<ByteArray>>(fake.generatePng("https://core.local", 128))

        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertContentEquals(pngHeader, ok.value.copyOfRange(0, 8))
        assertEquals(1, fake.calls.size)
        assertEquals(FakeQrCodeGenerator.Call("https://core.local", 128), fake.calls.single())

        val invalidSize = assertIs<Result.Err<CommonErrorCode>>(fake.generatePng("abc", 32))
        assertEquals(CommonErrorCode.QR_GENERATION_FAILED, invalidSize.code)

        fake.shouldFail = true
        val forcedFail = assertIs<Result.Err<CommonErrorCode>>(fake.generatePng("abc", 128))
        assertEquals(CommonErrorCode.QR_GENERATION_FAILED, forcedFail.code)
    }
}
