package com.uecesar.common.port;

import com.uecesar.common.model.CommonErrorCode;
import com.uecesar.common.model.Result;

/**
 * Puerto para codificación y decodificación Base64 estándar sin saltos de línea ni prefijos data URI.
 */
public interface Base64Codec {

    /**
     * Codifica un arreglo de bytes en Base64 estándar sin saltos de línea ni prefijo {@code data:...;base64,}.
     *
     * @param data bytes de entrada no nulos
     * @return representación en Base64 estándar
     */
    String encode(byte[] data);

    /**
     * Valida y decodifica una cadena Base64 estándar.
     *
     * @param encoded cadena codificada en Base64
     * @return {@link Result.Ok} con los bytes decodificados, o {@link Result.Err} con {@link CommonErrorCode#INVALID_BASE64}
     */
    Result<byte[], CommonErrorCode> decode(String encoded);
}
