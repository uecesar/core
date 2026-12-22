package com.uecesar.core.common.port

import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result

/**
 * Puerto de generación de códigos QR en formato `PNG` 100% offline.
 */
fun interface QrCodeGenerator {

    /**
     * Genera una imagen `PNG` de un código QR a partir de [content].
     *
     * @param content texto o URL a codificar (no puede estar vacío).
     * @param sizePx dimensión en píxeles (ancho y alto); debe ser `>= 64`.
     * @return [Result.Ok] con los bytes `PNG` válidos o [Result.Err] con [CommonErrorCode.QR_GENERATION_FAILED].
     */
    fun generatePng(content: String, sizePx: Int): Result<ByteArray, CommonErrorCode>
}
