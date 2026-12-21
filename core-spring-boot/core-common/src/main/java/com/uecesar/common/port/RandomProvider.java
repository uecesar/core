package com.uecesar.common.port;

import java.math.BigDecimal;

/**
 * Puerto para generación de valores aleatorios desacoplados para reglas y pruebas deterministas.
 */
public interface RandomProvider {

    /**
     * Devuelve un número decimal aleatorio en el rango semiabierto {@code [0.0, 1.0)}.
     *
     * @return valor decimal mayor o igual a 0.0 y menor que 1.0
     */
    BigDecimal nextDecimal01();
}
