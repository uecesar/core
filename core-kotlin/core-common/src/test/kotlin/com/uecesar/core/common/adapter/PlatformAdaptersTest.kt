package com.uecesar.core.common.adapter

import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PlatformAdaptersTest {

    @Test
    fun `systemClock devuelve instante UTC, epochMs y fecha ISO YYYY-MM-DD`() {
        val clock = SystemClock()

        val now = clock.nowUtc()
        assertTrue(clock.nowEpochMs() >= now.toEpochMilli() - 1_000L)
        assertTrue(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(clock.todayIso()))
    }

    @Test
    fun `uuidV7Generator genera UUIDv7 validos de 36 chars ordenables por tiempo`() {
        val generator = UuidV7Generator()
        val ids = List(20) { generator.newUuid() }

        ids.forEach { uuid ->
            assertEquals(7, uuid.version())
            assertEquals(2, uuid.variant())
            assertEquals(36, uuid.toString().length)
            assertEquals(uuid.toString().lowercase(), uuid.toString())
        }

        val asStrings = ids.map { it.toString() }
        assertEquals(asStrings.sorted(), asStrings)
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `sha256HashService devuelve exactamente el vector de prueba para abc`() {
        val hashService = Sha256HashService()
        val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

        val actual = hashService.sha256HexText("abc")

        assertEquals(expected, actual)
        assertTrue(Regex("^[0-9a-f]{64}$").matches(actual))
    }

    @Test
    fun `stdBase64Codec codifica sin saltos ni prefijo y rechaza entradas corruptas`() {
        val codec = StdBase64Codec()
        val payload = ByteArray(128) { it.toByte() }

        val encoded = codec.encode(payload)
        assertFalse(encoded.contains('\n'))
        assertFalse(encoded.contains('\r'))
        assertFalse(encoded.startsWith("data:"))

        val decoded = codec.decode(encoded)
        val ok = assertIs<Result.Ok<ByteArray>>(decoded)
        assertContentEquals(payload, ok.value)

        val invalid = codec.decode("data:image/png;base64,@@@invalid@@@")
        val err = assertIs<Result.Err<CommonErrorCode>>(invalid)
        assertEquals(CommonErrorCode.INVALID_BASE64, err.code)
    }

    @Test
    fun `secureRandomProvider genera valores siempre en el rango 0_0 a 1_0`() {
        val provider = SecureRandomProvider()

        repeat(1_000) {
            val value = provider.nextDecimal01()
            assertTrue(value >= 0.0 && value < 1.0, "Valor fuera de rango: $value")
        }
    }
}
