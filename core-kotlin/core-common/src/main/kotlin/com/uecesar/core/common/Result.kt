package com.uecesar.core.common

/**
 * Representación determinista del resultado de una operación de dominio.
 *
 * Modela de forma explícita un éxito ([Ok]) o un error tipado ([Err]) para evitar
 * excepciones silenciosas en reglas de negocio.
 *
 * @param T tipo del valor en caso de éxito.
 * @param E tipo del código de error en caso de fallo.
 */
sealed interface Result<out T, out E> {

    /** Indica si el resultado corresponde a un éxito ([Ok]). */
    val isOk: Boolean
        get() = this is Ok

    /** Indica si el resultado corresponde a un error ([Err]). */
    val isErr: Boolean
        get() = this is Err

    /**
     * Resultado exitoso con su [value] asociado.
     *
     * @property value valor producido por la operación.
     */
    data class Ok<out T>(val value: T) : Result<T, Nothing>

    /**
     * Resultado fallido con su código tipado y un mensaje descriptivo opcional.
     *
     * @property code código de error determinista.
     * @property message detalle opcional legible sobre el error.
     */
    data class Err<out E>(
        val code: E,
        val message: String? = null,
    ) : Result<Nothing, E>

    /**
     * Devuelve el valor si es [Ok], o `null` si es [Err].
     */
    fun valueOrNull(): T? = when (this) {
        is Ok -> value
        is Err -> null
    }

    /**
     * Devuelve el código de error si es [Err], o `null` si es [Ok].
     */
    fun errorCodeOrNull(): E? = when (this) {
        is Ok -> null
        is Err -> code
    }

    companion object {
        /**
         * Crea un resultado exitoso con [value].
         */
        fun <T> ok(value: T): Result<T, Nothing> = Ok(value)

        /**
         * Crea un resultado de error con [code] y un [message] opcional.
         */
        fun <E> err(code: E, message: String? = null): Result<Nothing, E> = Err(code, message)
    }
}

/**
 * Transforma el valor contenido cuando el resultado es [Result.Ok], preservando [Result.Err] sin cambios.
 *
 * @param transform función de transformación aplicada al valor exitoso.
 * @return nuevo [Result] con el valor transformado o el error original.
 */
inline fun <T, E, R> Result<T, E>.map(transform: (T) -> R): Result<R, E> = when (this) {
    is Result.Ok -> Result.Ok(transform(value))
    is Result.Err -> this
}

/**
 * Encadena otra operación que devuelve [Result] cuando el resultado actual es [Result.Ok].
 *
 * @param transform función que produce el siguiente [Result].
 * @return resultado encadenado o el error original.
 */
inline fun <T, E, R> Result<T, E>.flatMap(transform: (T) -> Result<R, E>): Result<R, E> = when (this) {
    is Result.Ok -> transform(value)
    is Result.Err -> this
}

/**
 * Reduce el resultado aplicando [onOk] en caso de éxito o [onErr] en caso de error.
 *
 * @param onOk función invocada con el valor si es [Result.Ok].
 * @param onErr función invocada con el código y mensaje si es [Result.Err].
 * @return valor resultante de la rama ejecutada.
 */
inline fun <T, E, R> Result<T, E>.fold(onOk: (T) -> R, onErr: (E, String?) -> R): R = when (this) {
    is Result.Ok -> onOk(value)
    is Result.Err -> onErr(code, message)
}
