package com.uecesar.core.common.adapter

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result
import com.uecesar.core.common.port.QrCodeGenerator

/**
 * Implementación 100% offline de [QrCodeGenerator] basada en ZXing `core`.
 *
 * No depende de `java.awt` ni `javax.imageio`, por lo que es compatible tanto con
 * pruebas JVM puras como con Android nativo.
 *
 * @property errorCorrection nivel de corrección de errores QR (por defecto [ErrorCorrectionLevel.M]).
 * @property margin margen de zona silenciosa en módulos (por defecto `2`).
 */
class ZxingQrCodeGenerator(
    private val errorCorrection: ErrorCorrectionLevel = ErrorCorrectionLevel.M,
    private val margin: Int = DEFAULT_MARGIN,
) : QrCodeGenerator {

    private val writer = QRCodeWriter()

    override fun generatePng(content: String, sizePx: Int): Result<ByteArray, CommonErrorCode> {
        if (content.isBlank()) {
            return Result.err(CommonErrorCode.QR_GENERATION_FAILED, "El contenido del QR no puede estar vacío.")
        }
        if (sizePx < MIN_SIZE_PX) {
            return Result.err(
                CommonErrorCode.QR_GENERATION_FAILED,
                "El tamaño sizePx debe ser mayor o igual a $MIN_SIZE_PX.",
            )
        }
        return encodeMatrixToPng(content, sizePx)
    }

    private fun encodeMatrixToPng(content: String, sizePx: Int): Result<ByteArray, CommonErrorCode> =
        try {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to Charsets.UTF_8.name(),
                EncodeHintType.ERROR_CORRECTION to errorCorrection,
                EncodeHintType.MARGIN to margin,
            )
            val matrix = writer.encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            Result.ok(BitMatrixPngEncoder.encode(matrix))
        } catch (ex: WriterException) {
            Result.err(CommonErrorCode.QR_GENERATION_FAILED, ex.message ?: "Error al codificar el código QR.")
        } catch (ex: IllegalArgumentException) {
            Result.err(CommonErrorCode.QR_GENERATION_FAILED, ex.message ?: "Parámetros inválidos para el QR.")
        }

    companion object {
        /** Tamaño mínimo permitido por la especificación en píxeles. */
        const val MIN_SIZE_PX: Int = 64

        /** Margen predeterminado en módulos de zona silenciosa. */
        const val DEFAULT_MARGIN: Int = 2
    }
}
