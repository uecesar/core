package com.uecesar.common.adapter;

import com.uecesar.common.model.CommonErrorCode;
import com.uecesar.common.model.Result;
import com.uecesar.common.port.Base64Codec;
import java.util.Base64;
import java.util.Objects;

/**
 * Implementación estándar de {@link Base64Codec} sin saltos de línea ni encabezados data URI.
 */
public final class StdBase64Codec implements Base64Codec {

    @Override
    public String encode(byte[] data) {
        Objects.requireNonNull(data, "data no puede ser nulo");
        return Base64.getEncoder().encodeToString(data);
    }

    @Override
    public Result<byte[], CommonErrorCode> decode(String encoded) {
        if (encoded == null) {
            return Result.err(CommonErrorCode.INVALID_BASE64, "La cadena Base64 no puede ser nula");
        }
        try {
            return Result.ok(Base64.getDecoder().decode(encoded));
        } catch (IllegalArgumentException e) {
            return Result.err(CommonErrorCode.INVALID_BASE64, "Formato Base64 inválido");
        }
    }
}
