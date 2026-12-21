package com.uecesar.common.port;

import com.uecesar.common.model.CommonErrorCode;
import com.uecesar.common.model.Result;

/**
 * Puerto para generación de códigos QR en formato PNG 100% offline.
 */
public interface QrCodeGenerator {

    /**
     * Genera una imagen PNG cuadrada que codifica el contenido indicado.
     *
     * @param content texto o URL no vacío a codificar
     * @param sizePx  tamaño en píxeles (debe ser {@code >= 64})
     * @return {@link Result.Ok} con los bytes PNG, o {@link Result.Err} con {@link CommonErrorCode#QR_GENERATION_FAILED}
     */
    Result<byte[], CommonErrorCode> generatePng(String content, int sizePx);
}
