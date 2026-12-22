package com.uecesar.core.common.testing

import com.uecesar.core.common.port.IdGenerator
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Doble determinista de [IdGenerator] que genera UUIDs secuenciales ordenables
 * con bits de versión 7 y variante RFC 9562 (`00000000-0000-7000-8000-000000000001`, ...).
 *
 * @param startAt valor inicial del contador secuencial (por defecto `1L`, debe ser `>= 1`).
 */
class SequentialIdGenerator(
    startAt: Long = 1L,
) : IdGenerator {

    private val counter: AtomicLong

    init {
        require(startAt >= 1L) { "startAt debe ser mayor o igual a 1." }
        counter = AtomicLong(startAt)
    }

    override fun newUuid(): UUID {
        val sequence = counter.getAndIncrement()
        val mostSigBits = 0x0000000000007000L
        val leastSigBits = (0x8000L shl 48) or (sequence and 0x0000FFFFFFFFFFFFL)
        return UUID(mostSigBits, leastSigBits)
    }

    /**
     * Reinicia la secuencia al valor [startAt] (por defecto `1L`).
     */
    fun reset(startAt: Long = 1L) {
        require(startAt >= 1L) { "startAt debe ser mayor o igual a 1." }
        counter.set(startAt)
    }
}
