package com.uecesar.core.common

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

/**
 * Envoltorio HTTP estándar del ecosistema `core`.
 *
 * Serializa `timestamp` (ISO-8601 UTC), `status`, `message` y `data`, omitiendo el campo
 * `data` en JSON cuando su valor es `null` (usando [defaultJson] o `explicitNulls = false`).
 *
 * @param T tipo de la carga útil devuelta en [data].
 * @property timestamp instante UTC de emisión de la respuesta.
 * @property status código de estado HTTP (200, 201, 400, 401, 403, 404, 409, 429, 500).
 * @property message mensaje descriptivo del resultado de la operación.
 * @property data carga útil opcional; se omite en JSON cuando es `null`.
 */
@Serializable
data class ApiResponse<T>(
    @Serializable(with = InstantIsoSerializer::class)
    val timestamp: Instant,
    val status: Int,
    val message: String,
    val data: T? = null,
) {
    init {
        require(status in 100..599) { "El código HTTP status debe estar entre 100 y 599." }
        require(message.isNotBlank()) { "El campo message no puede estar vacío." }
    }

    companion object {
        /**
         * Configuración JSON estándar para serializar [ApiResponse] omitiendo campos nulos.
         */
        val defaultJson: Json = Json {
            explicitNulls = false
            encodeDefaults = false
        }

        /**
         * Crea una respuesta exitosa con código HTTP [status] (200 por defecto).
         *
         * @param message mensaje descriptivo de éxito.
         * @param data carga útil opcional.
         * @param status código HTTP de éxito (por defecto `200`).
         * @param timestamp instante UTC de emisión (por defecto `Instant.now()`).
         */
        fun <T> success(
            message: String,
            data: T? = null,
            status: Int = 200,
            timestamp: Instant = Instant.now(),
        ): ApiResponse<T> = ApiResponse(
            timestamp = timestamp,
            status = status,
            message = message,
            data = data,
        )

        /**
         * Crea una respuesta de error sin carga útil (`data = null`).
         *
         * @param status código HTTP de error (400..599).
         * @param message mensaje descriptivo del error.
         * @param timestamp instante UTC de emisión (por defecto `Instant.now()`).
         */
        fun <T> error(
            status: Int,
            message: String,
            timestamp: Instant = Instant.now(),
        ): ApiResponse<T> = ApiResponse(
            timestamp = timestamp,
            status = status,
            message = message,
            data = null,
        )
    }
}
