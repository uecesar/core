package com.uecesar.core.common.adapter

import com.uecesar.core.common.port.RandomProvider
import java.security.SecureRandom

/**
 * Implementación criptográficamente segura de [RandomProvider] basada en [SecureRandom].
 *
 * @property secureRandom instancia de [SecureRandom] reutilizada de forma segura entre hilos.
 */
class SecureRandomProvider(
    private val secureRandom: SecureRandom = SecureRandom(),
) : RandomProvider {

    override fun nextDecimal01(): Double = secureRandom.nextDouble()
}
