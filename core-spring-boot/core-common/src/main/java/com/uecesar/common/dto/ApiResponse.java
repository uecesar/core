package com.uecesar.common.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Objects;

/**
 * Contrato estándar de respuesta HTTP para todos los backends derivados de {@code core}.
 * Omite {@code data} en la serialización JSON cuando es nulo.
 *
 * @param timestamp instante UTC en que se genera la respuesta
 * @param status    código de estado HTTP
 * @param message   mensaje legible del resultado
 * @param data      carga útil opcional (se omite si es nula)
 * @param <T>       tipo de la carga útil
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        @JsonFormat(shape = JsonFormat.Shape.STRING, timezone = "UTC") Instant timestamp,
        int status,
        String message,
        T data) {

    public ApiResponse {
        Objects.requireNonNull(timestamp, "timestamp no puede ser nulo");
        Objects.requireNonNull(message, "message no puede ser nulo");
    }

    /** Crea una respuesta exitosa con estado HTTP {@code 200} y reloj del sistema. */
    public static <T> ApiResponse<T> success(String message, T data) {
        return success(200, message, data, Instant.now());
    }

    /** Crea una respuesta exitosa con estado HTTP y marca temporal explícitos. */
    public static <T> ApiResponse<T> success(int status, String message, T data, Instant timestamp) {
        return new ApiResponse<>(timestamp, status, message, data);
    }

    /** Crea una respuesta de error sin carga útil usando el reloj del sistema. */
    public static <T> ApiResponse<T> error(int status, String message) {
        return error(status, message, Instant.now());
    }

    /** Crea una respuesta de error sin carga útil y con marca temporal explícita. */
    public static <T> ApiResponse<T> error(int status, String message, Instant timestamp) {
        return new ApiResponse<>(timestamp, status, message, null);
    }
}
