package com.uecesar.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResultTest {

    @Test
    fun `ok expone valor y soporta map, flatMap y fold`() {
        val result: Result<Int, CommonErrorCode> = Result.ok(10)

        assertTrue(result.isOk)
        assertFalse(result.isErr)
        assertEquals(10, result.valueOrNull())
        assertNull(result.errorCodeOrNull())

        val mapped = result.map { it * 2 }
        assertEquals(Result.Ok(20), mapped)

        val chained = mapped.flatMap { Result.ok(it.toString()) }
        assertEquals(Result.Ok("20"), chained)

        val folded = chained.fold(onOk = { "valor=$it" }, onErr = { code, _ -> "error=$code" })
        assertEquals("valor=20", folded)
    }

    @Test
    fun `err preserva codigo y mensaje opcional al encadenar operaciones`() {
        val result: Result<Int, CommonErrorCode> = Result.err(CommonErrorCode.INVALID_BASE64, "formato corrupto")

        assertFalse(result.isOk)
        assertTrue(result.isErr)
        assertNull(result.valueOrNull())
        assertEquals(CommonErrorCode.INVALID_BASE64, result.errorCodeOrNull())

        val mapped = result.map { it * 2 }
        val chained = mapped.flatMap { Result.ok(it.toString()) }
        assertEquals<Result<*, CommonErrorCode>>(result, chained)

        val folded = chained.fold(
            onOk = { "valor=$it" },
            onErr = { code, message -> "$code:$message" },
        )
        assertEquals("INVALID_BASE64:formato corrupto", folded)
    }
}
