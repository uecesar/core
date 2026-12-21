package com.uecesar.common.testing;

import com.uecesar.common.port.RandomProvider;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Doble determinista de {@link RandomProvider} que devuelve un valor decimal constante en {@code [0.0, 1.0)}.
 */
public final class FixedRandomProvider implements RandomProvider {

    private final BigDecimal value;

    /**
     * Crea el proveedor con un valor fijo validado en el rango {@code [0.0, 1.0)}.
     *
     * @param value decimal mayor o igual a {@code 0.0} y menor que {@code 1.0}
     */
    public FixedRandomProvider(BigDecimal value) {
        Objects.requireNonNull(value, "value no puede ser nulo");
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("value debe estar en el rango [0.0, 1.0)");
        }
        this.value = value;
    }

    @Override
    public BigDecimal nextDecimal01() {
        return value;
    }
}
