package com.uecesar.core.common.testing

import com.uecesar.core.common.port.Clock
import java.time.Duration
import java.time.Instant

/**
 * Doble determinista de [Clock] para pruebas unitarias reproducibles.
 *
 * Permite fijar o avanzar el tiempo UTC de forma controlada sin depender del reloj real.
 *
 * @param initialInstant instante inicial en UTC (por defecto `2026-01-01T00:00:00Z`).
 */
class FixedClock(
    initialInstant: Instant = DEFAULT_INSTANT,
) : Clock {

    @Volatile
    private var current: Instant = initialInstant

    override fun nowUtc(): Instant = current

    /**
     * Establece un nuevo instante UTC exacto.
     */
    fun set(instant: Instant) {
        current = instant
    }

    /**
     * Avanza el reloj en la [duration] indicada.
     */
    fun advance(duration: Duration) {
        current = current.plus(duration)
    }

    /**
     * Avanza el reloj en [millis] milisegundos.
     */
    fun advanceMillis(millis: Long) {
        current = current.plusMillis(millis)
    }

    companion object {
        /** Instante UTC predeterminado para pruebas. */
        val DEFAULT_INSTANT: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }
}
