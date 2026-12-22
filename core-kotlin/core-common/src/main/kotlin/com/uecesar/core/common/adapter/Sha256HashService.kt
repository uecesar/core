package com.uecesar.core.common.adapter

import com.uecesar.core.common.port.HashService
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Implementación estándar de [HashService] usando `SHA-256` del proveedor criptográfico JVM.
 */
class Sha256HashService : HashService {

    override fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance(ALGORITHM).digest(data)
        return HEX_FORMAT.formatHex(digest)
    }

    private companion object {
        const val ALGORITHM = "SHA-256"
        val HEX_FORMAT: HexFormat = HexFormat.of()
    }
}
