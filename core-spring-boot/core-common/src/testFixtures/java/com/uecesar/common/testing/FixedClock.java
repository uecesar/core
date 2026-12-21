package com.uecesar.common.testing;

import com.uecesar.common.port.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Doble determinista de {@link Clock} para pruebas unitarias reproducibles en los módulos {@code 01..08}.
 */
public final class FixedClock implements Clock {

    private Instant current;

    /**
     * Crea un reloj fijo posicionado en el instante indicado.
     *
     * @param initial instante inicial en UTC no nulo
     */
    public FixedClock(Instant initial) {
        this.current = Objects.requireNonNull(initial, "initial no puede ser nulo");
    }

    /**
     * Avanza el reloj en la duración indicada (permite valores negativos para retroceder).
     *
     * @param duration desplazamiento temporal no nulo
     */
    public void advance(Duration duration) {
        Objects.requireNonNull(duration, "duration no puede ser nulo");
        this.current = this.current.plus(duration);
    }

    @Override
    public Instant nowUtc() {
        return current;
    }

    @Override
    public long nowEpochMs() {
        return current.toEpochMilli();
    }

    @Override
    public String todayIso() {
        return LocalDate.ofInstant(current, ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE);
    }
}
