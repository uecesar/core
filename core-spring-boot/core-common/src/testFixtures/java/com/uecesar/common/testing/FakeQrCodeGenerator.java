package com.uecesar.common.testing;

import com.uecesar.common.model.CommonErrorCode;
import com.uecesar.common.model.Result;
import com.uecesar.common.port.QrCodeGenerator;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Doble en memoria de {@link QrCodeGenerator} que respeta las validaciones del contrato
 * y devuelve bytes con cabecera PNG válida sin invocar librerías de renderizado.
 */
public final class FakeQrCodeGenerator implements QrCodeGenerator {

    private static final int MIN_SIZE_PX = 64;
    private static final byte[] PNG_HEADER = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    @Override
    public Result<byte[], CommonErrorCode> generatePng(String content, int sizePx) {
        if (content == null || content.isBlank()) {
            return Result.err(CommonErrorCode.QR_GENERATION_FAILED, "El contenido del QR no puede estar vacío");
        }
        if (sizePx < MIN_SIZE_PX) {
            return Result.err(CommonErrorCode.QR_GENERATION_FAILED, "sizePx debe ser mayor o igual a 64");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(PNG_HEADER);
        out.writeBytes((content + ":" + sizePx).getBytes(StandardCharsets.UTF_8));
        return Result.ok(out.toByteArray());
    }
}
