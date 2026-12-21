package com.uecesar.common.adapter;

import com.uecesar.common.port.HashService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Implementación estándar de {@link HashService} usando {@link MessageDigest} con algoritmo SHA-256.
 */
public final class Sha256HashService implements HashService {

    private static final HexFormat LOWERCASE_HEX = HexFormat.of();

    @Override
    public String sha256Hex(byte[] data) {
        Objects.requireNonNull(data, "data no puede ser nulo");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            return LOWERCASE_HEX.formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible en la JVM", e);
        }
    }

    @Override
    public String sha256HexText(String text) {
        Objects.requireNonNull(text, "text no puede ser nulo");
        return sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }
}
