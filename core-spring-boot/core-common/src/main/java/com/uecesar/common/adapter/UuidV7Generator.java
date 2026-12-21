package com.uecesar.common.adapter;

import com.github.f4b6a3.uuid.UuidCreator;
import com.uecesar.common.port.IdGenerator;
import java.util.UUID;

/**
 * Implementación de {@link IdGenerator} basada en UUIDv7 (RFC 9562), ordenable cronológicamente
 * y compatible con generación 100% offline.
 */
public final class UuidV7Generator implements IdGenerator {

    @Override
    public UUID newUuid() {
        return UuidCreator.getTimeOrderedEpoch();
    }
}
