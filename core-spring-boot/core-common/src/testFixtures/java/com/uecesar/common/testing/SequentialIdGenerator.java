package com.uecesar.common.testing;

import com.uecesar.common.port.IdGenerator;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Doble determinista de {@link IdGenerator} que emite UUIDs secuenciales en formato canónico.
 */
public final class SequentialIdGenerator implements IdGenerator {

    private static final long VERSION_7_MSB = 0x0000_0000_0000_7000L;
    private static final long VARIANT_RFC_BASE_LSB = 0x8000_0000_0000_0000L;
    private final AtomicLong counter;

    /** Crea el generador iniciando en el índice {@code 1}. */
    public SequentialIdGenerator() {
        this(1L);
    }

    /**
     * Crea el generador iniciando en el valor indicado.
     *
     * @param startValue primer índice entero a emitir
     */
    public SequentialIdGenerator(long startValue) {
        this.counter = new AtomicLong(startValue);
    }

    @Override
    public UUID newUuid() {
        long next = counter.getAndIncrement();
        return new UUID(VERSION_7_MSB, VARIANT_RFC_BASE_LSB | next);
    }
}
