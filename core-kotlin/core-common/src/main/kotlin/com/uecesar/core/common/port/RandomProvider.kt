package com.uecesar.core.common.port

/**
 * Puerto proveedor de valores pseudoaleatorios desacoplado para permitir pruebas deterministas.
 */
fun interface RandomProvider {

    /**
     * Genera un número decimal en el rango semiabierto `[0.0, 1.0)`.
     */
    fun nextDecimal01(): Double
}
