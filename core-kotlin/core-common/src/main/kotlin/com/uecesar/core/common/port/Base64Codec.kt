package com.uecesar.core.common.port

import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result

/**
 * Puerto de codificación y decodificación Base64 estándar sin saltos de línea ni prefijos data URI.
 */
interface Base64Codec {

    /**
     * Codifica [data] en Base64 estándar sin saltos de línea ni prefijo `data:...;base64,`.
     *
     * @param data bytes a codificar.
     * @return representación Base64 estándar.
     */
    fun encode(data: ByteArray): String

    /**
     * Decodifica una cadena Base64 estándar validando su formato.
     *
     * @param encoded cadena Base64 a decodificar.
     * @return [Result.Ok] con los bytes decodificados o [Result.Err] con [CommonErrorCode.INVALID_BASE64].
     */
    fun decode(encoded: String): Result<ByteArray, CommonErrorCode>
}
