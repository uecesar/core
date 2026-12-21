package com.uecesar.common.adapter;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.uecesar.common.model.CommonErrorCode;
import com.uecesar.common.model.Result;
import com.uecesar.common.port.QrCodeGenerator;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Implementación offline de {@link QrCodeGenerator} basada en ZXing.
 * Genera imágenes PNG cuadradas codificando el contenido en UTF-8.
 */
public final class ZxingQrCodeGenerator implements QrCodeGenerator {

    private static final int MIN_SIZE_PX = 64;
    private static final int QUIET_ZONE_MODULES = 4;
    private static final Map<EncodeHintType, Object> HINTS = Map.of(
            EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name(),
            EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN, QUIET_ZONE_MODULES
    );

    @Override
    public Result<byte[], CommonErrorCode> generatePng(String content, int sizePx) {
        if (content == null || content.isBlank()) {
            return Result.err(CommonErrorCode.QR_GENERATION_FAILED, "El contenido del QR no puede estar vacío");
        }
        if (sizePx < MIN_SIZE_PX) {
            return Result.err(CommonErrorCode.QR_GENERATION_FAILED, "sizePx debe ser mayor o igual a 64");
        }
        return encodeToPng(content, sizePx);
    }

    private Result<byte[], CommonErrorCode> encodeToPng(String content, int sizePx) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, HINTS);
            MatrixToImageWriter.writeToStream(matrix, "PNG", output);
            return Result.ok(output.toByteArray());
        } catch (WriterException | IOException e) {
            return Result.err(CommonErrorCode.QR_GENERATION_FAILED, "No se pudo generar el código QR");
        }
    }
}
