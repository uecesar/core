package com.uecesar.core.common.testing

import com.uecesar.core.common.port.RandomProvider
import java.util.concurrent.atomic.AtomicInteger

/**
 * Doble determinista de [RandomProvider] que devuelve valores predefinidos en orden cíclico.
 *
 * Todos los valores deben pertenecer al rango `[0.0, 1.0)` respetando el contrato del puerto.
 *
 * @param values secuencia no vacía de valores decimales en `[0.0, 1.0)`.
 */
class FixedRandomProvider(
    vararg values: Double = doubleArrayOf(0.5),
) : RandomProvider {

    private val sequence: DoubleArray = values.copyOf()
    private val index = AtomicInteger(0)

    init {
        require(sequence.isNotEmpty()) { "Debe proporcionarse al menos un valor." }
        sequence.forEach { value ->
            require(value >= 0.0 && value < 1.0) {
                "Cada valor debe estar en el rango [0.0, 1.0), recibido: $value"
            }
        }
    }

    override fun nextDecimal01(): Double {
        val currentIndex = Math.floorMod(index.getAndIncrement(), sequence.size)
        return sequence[currentIndex]
    }

    /**
     * Reinicia el puntero de lectura al inicio de la secuencia.
     */
    fun reset() {
        index.set(0)
    }
}
