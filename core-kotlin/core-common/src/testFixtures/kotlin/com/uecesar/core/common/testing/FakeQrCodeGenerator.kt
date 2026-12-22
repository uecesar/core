package com.uecesar.core.common.testing

import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result
import com.uecesar.core.common.port.QrCodeGenerator
import java.util.Base64

/**
 * Doble determinista en memoria de [QrCodeGenerator] para pruebas unitarias rápidas.
 *
 * Respeta las mismas validaciones de entrada (`content` no vacío y `sizePx >= 64`)
 * y registra las invocaciones recibidas para su verificación en pruebas.
 *
 * @property shouldFail si es `true`, fuerza un fallo [CommonErrorCode.QR_GENERATION_FAILED].
 */
class FakeQrCodeGenerator(
    var shouldFail: Boolean = false,
) : QrCodeGenerator {

    /** Registro inmutable de una invocación a [generatePng]. */
    data class Call(val content: String, val sizePx: Int)

    private val recordedCalls = mutableListOf<Call>()

    /** Lista de invocaciones registradas hasta el momento. */
    val calls: List<Call>
        get() = recordedCalls.toList()

    override fun generatePng(content: String, sizePx: Int): Result<ByteArray, CommonErrorCode> {
        recordedCalls.add(Call(content, sizePx))

        if (shouldFail || content.isBlank() || sizePx < MIN_SIZE_PX) {
            return Result.err(
                code = CommonErrorCode.QR_GENERATION_FAILED,
                message = "Fallo simulado o parámetros inválidos en FakeQrCodeGenerator.",
            )
        }
        return Result.ok(MINIMAL_VALID_PNG.copyOf())
    }

    /**
     * Limpia el historial de invocaciones registradas.
     */
    fun clearCalls() {
        recordedCalls.clear()
    }

    private companion object {
        const val MIN_SIZE_PX = 64

        // PNG válido de 1x1 píxel en escala de grises (cabecera y chunks RFC 2083 válidos).
        val MINIMAL_VALID_PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAAAAAA6fptVAAAACklEQVR4nGNgAAAAAgABSK+kcQAAAABJRU5ErkJggg==",
        )
    }
}
