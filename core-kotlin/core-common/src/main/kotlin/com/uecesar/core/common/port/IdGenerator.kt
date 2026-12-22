package com.uecesar.core.common.port

import java.util.UUID

/**
 * Puerto generador de identificadores únicos (`UUID`) sin requerir red ni base de datos.
 *
 * Las implementaciones deben priorizar UUIDv7 (RFC 9562) ordenable cronológicamente.
 */
fun interface IdGenerator {

    /**
     * Genera un nuevo [UUID] estándar de 36 caracteres (preferiblemente UUIDv7).
     */
    fun newUuid(): UUID
}
