package com.uecesar.core.common.adapter

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.uecesar.core.common.CommonErrorCode
import com.uecesar.core.common.Result
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class ZxingQrCodeGeneratorTest {

    private val generator = ZxingQrCodeGenerator()

    @Test
    fun `generatePng genera un PNG valido y decodificable sin conexion`() {
        val expectedContent = "https://core.uecesar.dev/verify/019485a2-7c3b-7e10-8a1b-4f9e2d1c3b5a"
        val result = generator.generatePng(expectedContent, 256)

        val ok = assertIs<Result.Ok<ByteArray>>(result)
        val pngBytes = ok.value

        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertContentEquals(pngHeader, pngBytes.copyOfRange(0, 8))

        val image = assertNotNull(ImageIO.read(ByteArrayInputStream(pngBytes)))
        assertEquals(256, image.width)
        assertEquals(256, image.height)

        val pixels = IntArray(image.width * image.height)
        image.getRGB(0, 0, image.width, image.height, pixels, 0, image.width)
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, pixels)))
        val decoded = QRCodeReader().decode(bitmap)
        assertEquals(expectedContent, decoded.text)
    }

    @Test
    fun `generatePng falla con QR_GENERATION_FAILED cuando content esta vacio`() {
        val empty = generator.generatePng("", 128)
        val blank = generator.generatePng("   ", 128)

        assertEquals(CommonErrorCode.QR_GENERATION_FAILED, assertIs<Result.Err<CommonErrorCode>>(empty).code)
        assertEquals(CommonErrorCode.QR_GENERATION_FAILED, assertIs<Result.Err<CommonErrorCode>>(blank).code)
    }

    @Test
    fun `generatePng falla con QR_GENERATION_FAILED cuando sizePx es menor a 64`() {
        val tooSmall = generator.generatePng("hola", 63)
        val zero = generator.generatePng("hola", 0)

        assertEquals(CommonErrorCode.QR_GENERATION_FAILED, assertIs<Result.Err<CommonErrorCode>>(tooSmall).code)
        assertEquals(CommonErrorCode.QR_GENERATION_FAILED, assertIs<Result.Err<CommonErrorCode>>(zero).code)
    }
}
