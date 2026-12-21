package com.uecesar.common.port;

/**
 * Puerto para cálculo de resúmenes criptográficos SHA-256 en formato hexadecimal en minúsculas.
 */
public interface HashService {

    /**
     * Calcula el hash SHA-256 de un arreglo de bytes.
     *
     * @param data bytes de entrada no nulos
     * @return cadena de 64 caracteres hexadecimales en minúsculas
     */
    String sha256Hex(byte[] data);

    /**
     * Codifica el texto en UTF-8 y calcula su hash SHA-256.
     *
     * @param text texto de entrada no nulo
     * @return cadena de 64 caracteres hexadecimales en minúsculas
     */
    String sha256HexText(String text);
}
