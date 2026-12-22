package com.uecesar.core.common.adapter

import com.uecesar.core.common.port.Clock
import java.time.Instant

/**
 * Implementación estándar de [Clock] basada en el reloj del sistema en UTC.
 *
 * @property delegate reloj JVM subyacente (UTC por defecto).
 */
class SystemClock(
    private val delegate: java.time.Clock = java.time.Clock.systemUTC(),
) : Clock {

    override fun nowUtc(): Instant = delegate.instant()
}
