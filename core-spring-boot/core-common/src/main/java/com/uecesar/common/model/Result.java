package com.uecesar.common.model;

import java.util.Objects;

/**
 * Representación explícita del resultado de una operación que puede finalizar en éxito ({@link Ok})
 * o en error tipado ({@link Err}).
 *
 * @param <T> tipo del valor retornado en caso de éxito
 * @param <E> tipo del código de error retornado en caso de fallo
 */
public sealed interface Result<T, E> permits Result.Ok, Result.Err {

    /**
     * Resultado exitoso.
     *
     * @param value valor resultante
     * @param <T>   tipo del valor
     * @param <E>   tipo del código de error
     */
    record Ok<T, E>(T value) implements Result<T, E> {
    }

    /**
     * Resultado fallido con código de error tipado y mensaje opcional.
     *
     * @param code    código de error no nulo
     * @param message detalle opcional del error
     * @param <T>     tipo del valor
     * @param <E>     tipo del código de error
     */
    record Err<T, E>(E code, String message) implements Result<T, E> {
        public Err {
            Objects.requireNonNull(code, "code no puede ser nulo");
        }
    }

    /** Crea un resultado exitoso. */
    static <T, E> Result<T, E> ok(T value) {
        return new Ok<>(value);
    }

    /** Crea un resultado fallido sin mensaje adicional. */
    static <T, E> Result<T, E> err(E code) {
        return new Err<>(code, null);
    }

    /** Crea un resultado fallido con mensaje descriptivo opcional. */
    static <T, E> Result<T, E> err(E code, String message) {
        return new Err<>(code, message);
    }

    /** Indica si el resultado corresponde a éxito. */
    default boolean isOk() {
        return this instanceof Ok<T, E>;
    }

    /** Indica si el resultado corresponde a error. */
    default boolean isErr() {
        return this instanceof Err<T, E>;
    }
}
