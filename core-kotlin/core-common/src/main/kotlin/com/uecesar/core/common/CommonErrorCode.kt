package com.uecesar.core.common

/**
 * Códigos de error transversales definidos por el módulo `core-common`.
 */
enum class CommonErrorCode {
    /** El identificador UUID no cumple el formato canónico esperado. */
    INVALID_UUID,

    /** La cadena Base64 recibida es nula, vacía o tiene formato corrupto. */
    INVALID_BASE64,

    /** Falló la validación de entrada o la generación local del código QR. */
    QR_GENERATION_FAILED,

    /** Error interno no esperado durante la ejecución de una primitiva base. */
    INTERNAL_ERROR,
}
