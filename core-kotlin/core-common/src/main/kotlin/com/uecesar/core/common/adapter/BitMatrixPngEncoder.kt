package com.uecesar.core.common.adapter

import com.google.zxing.common.BitMatrix
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/**
 * Codificador PNG en escala de grises (8 bits) puro sobre JVM/Android
 * sin dependencias de `java.awt` ni `javax.imageio`.
 */
internal object BitMatrixPngEncoder {

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    fun encode(matrix: BitMatrix): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(PNG_SIGNATURE)
        writeChunk(output, "IHDR", buildIhdr(matrix.width, matrix.height))
        writeChunk(output, "IDAT", buildIdat(matrix))
        writeChunk(output, "IEND", ByteArray(0))
        return output.toByteArray()
    }

    private fun buildIhdr(width: Int, height: Int): ByteArray {
        val buffer = ByteArrayOutputStream(13)
        DataOutputStream(buffer).use { out ->
            out.writeInt(width)
            out.writeInt(height)
            out.writeByte(8) // profundidad de bits: 8
            out.writeByte(0) // tipo de color: escala de grises
            out.writeByte(0) // compresión: deflate
            out.writeByte(0) // filtro: adaptativo estándar
            out.writeByte(0) // entrelazado: ninguno
        }
        return buffer.toByteArray()
    }

    private fun buildIdat(matrix: BitMatrix): ByteArray {
        val compressed = ByteArrayOutputStream()
        DeflaterOutputStream(compressed).use { deflater ->
            val row = ByteArray(matrix.width + 1)
            for (y in 0 until matrix.height) {
                row[0] = 0 // filtro None
                for (x in 0 until matrix.width) {
                    row[x + 1] = if (matrix[x, y]) 0x00 else 0xFF.toByte()
                }
                deflater.write(row)
            }
        }
        return compressed.toByteArray()
    }

    private fun writeChunk(output: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value.toInt()

        val out = DataOutputStream(output)
        out.writeInt(data.size)
        out.write(typeBytes)
        out.write(data)
        out.writeInt(crc)
    }
}
