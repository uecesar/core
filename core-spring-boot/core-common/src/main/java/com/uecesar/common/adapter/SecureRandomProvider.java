package com.uecesar.common.adapter;

import com.uecesar.common.port.RandomProvider;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.Objects;

/**
 * Implementación criptográficamente segura de {@link RandomProvider} respaldada por {@link SecureRandom}.
 */
public final class SecureRandomProvider implements RandomProvider {

    private final SecureRandom secureRandom;

    /** Crea el proveedor con una instancia estándar de {@link SecureRandom}. */
    public SecureRandomProvider() {
        this(new SecureRandom());
    }

    /**
     * Crea el proveedor usando una instancia inyectada de {@link SecureRandom}.
     *
     * @param secureRandom generador criptográfico no nulo
     */
    public SecureRandomProvider(SecureRandom secureRandom) {
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom no puede ser nulo");
    }

    @Override
    public BigDecimal nextDecimal01() {
        return BigDecimal.valueOf(secureRandom.nextDouble());
    }
}
