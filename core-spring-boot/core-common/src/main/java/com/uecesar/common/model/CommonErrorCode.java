package com.uecesar.common.model;

/**
 * Códigos de error deterministas compartidos por las primitivas de {@code core-common}.
 */
public enum CommonErrorCode {
    /** El identificador recibido no cumple el formato UUID canónico. */
    INVALID_UUID,
    /** La cadena codificada no es Base64 estándar válido. */
    INVALID_BASE64,
    /** No fue posible generar la imagen PNG del código QR. */
    QR_GENERATION_FAILED,
    /** Error interno inesperado al ejecutar una operación común. */
    INTERNAL_ERROR
}
