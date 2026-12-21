package com.uecesar.common.port;

import java.time.Instant;

/**
 * Puerto de reloj desacoplado en UTC para permitir reglas deterministas y pruebas reproducibles.
 */
public interface Clock {

    /**
     * Devuelve el instante actual en UTC.
     *
     * @return instante actual en UTC
     */
    Instant nowUtc();

    /**
     * Devuelve el tiempo Unix actual en milisegundos.
     *
     * @return milisegundos transcurridos desde el epoch Unix
     */
    long nowEpochMs();

    /**
     * Devuelve la fecha actual en UTC con formato ISO-8601 ({@code YYYY-MM-DD}).
     *
     * @return fecha actual en formato {@code YYYY-MM-DD}
     */
    String todayIso();
}
