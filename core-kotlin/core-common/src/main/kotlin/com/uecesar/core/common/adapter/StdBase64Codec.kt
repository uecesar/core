package com.uecesar.core.common.adapter

import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result
import com.uecesar.core.common.port.Base64Codec
import java.util.Base64

/**
 * Implementación estándar de [Base64Codec] respaldada por `java.util.Base64`.
 *
 * No inserta saltos de línea ni prefijos `data:...;base64,`.
 */
class StdBase64Codec : Base64Codec {

    override fun encode(data: ByteArray): String =
        Base64.getEncoder().encodeToString(data)

    override fun decode(encoded: String): Result<ByteArray, CommonErrorCode> =
        try {
            Result.ok(Base64.getDecoder().decode(encoded))
        } catch (ex: IllegalArgumentException) {
            Result.err(
                code = CommonErrorCode.INVALID_BASE64,
                message = ex.message ?: "Cadena Base64 inválida.",
            )
        }
}
