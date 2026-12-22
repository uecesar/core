package com.uecesar.core.common.port

import java.time.Instant
import java.time.ZoneOffset

/**
 * Puerto de reloj determinista en UTC para desacoplar el tiempo del sistema
 * y permitir pruebas reproducibles en todos los módulos del core.
 */
fun interface Clock {

    /**
     * Devuelve el instante actual en UTC.
     */
    fun nowUtc(): Instant

    /**
     * Devuelve el timestamp Unix actual en milisegundos (UTC).
     */
    fun nowEpochMs(): Long = nowUtc().toEpochMilli()

    /**
     * Devuelve la fecha actual en UTC con formato ISO-8601 (`YYYY-MM-DD`).
     */
    fun todayIso(): String = nowUtc().atOffset(ZoneOffset.UTC).toLocalDate().toString()
}
