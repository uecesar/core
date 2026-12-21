package com.uecesar.common.adapter;

import com.uecesar.common.port.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Implementación estándar de {@link Clock} respaldada por el reloj del sistema en UTC.
 */
public final class SystemClock implements Clock {

    @Override
    public Instant nowUtc() {
        return Instant.now();
    }

    @Override
    public long nowEpochMs() {
        return nowUtc().toEpochMilli();
    }

    @Override
    public String todayIso() {
        return LocalDate.ofInstant(nowUtc(), ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE);
    }
}
