package com.uecesar.core.common.adapter

import com.github.f4b6a3.uuid.UuidCreator
import com.uecesar.core.common.port.IdGenerator
import java.util.UUID

/**
 * Implementación estándar de [IdGenerator] que genera UUIDv7 (RFC 9562)
 * ordenables cronológicamente con contador monotónico mediante `uuid-creator`.
 */
class UuidV7Generator : IdGenerator {

    override fun newUuid(): UUID = UuidCreator.getTimeOrderedEpoch()
}
