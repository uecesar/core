package com.uecesar.core.common.port

/**
 * Puerto de hashing criptográfico base (`SHA-256`).
 */
fun interface HashService {

    /**
     * Calcula el hash SHA-256 de [data] y lo devuelve como cadena hexadecimal
     * de exactamente 64 caracteres en minúsculas (`^[0-9a-f]{64}$`).
     *
     * @param data bytes de entrada.
     * @return resumen SHA-256 en hexadecimal minúsculas.
     */
    fun sha256Hex(data: ByteArray): String

    /**
     * Codifica [text] como `UTF-8` y calcula su hash SHA-256 en hexadecimal minúsculas.
     *
     * @param text texto de entrada.
     * @return resumen SHA-256 de 64 caracteres en minúsculas.
     */
    fun sha256HexText(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))
}
