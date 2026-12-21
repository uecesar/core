package com.uecesar.common.port;

import java.util.UUID;

/**
 * Puerto para generación de identificadores únicos universales (preferiblemente UUIDv7 - RFC 9562).
 */
public interface IdGenerator {

    /**
     * Genera un nuevo UUID estándar de 36 caracteres sin requerir red ni base de datos.
     *
     * @return identificador UUID único
     */
    UUID newUuid();
}
