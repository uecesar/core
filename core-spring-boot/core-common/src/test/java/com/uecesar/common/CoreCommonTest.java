package com.uecesar.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.uecesar.common.adapter.SecureRandomProvider;
import com.uecesar.common.adapter.Sha256HashService;
import com.uecesar.common.adapter.StdBase64Codec;
import com.uecesar.common.adapter.SystemClock;
import com.uecesar.common.adapter.UuidV7Generator;
import com.uecesar.common.adapter.ZxingQrCodeGenerator;
import com.uecesar.common.dto.ApiResponse;
import com.uecesar.common.model.CommonErrorCode;
import com.uecesar.common.model.Result;
import com.uecesar.common.port.Base64Codec;
import com.uecesar.common.port.Clock;
import com.uecesar.common.port.HashService;
import com.uecesar.common.port.IdGenerator;
import com.uecesar.common.port.QrCodeGenerator;
import com.uecesar.common.testing.FakeQrCodeGenerator;
import com.uecesar.common.testing.FixedClock;
import com.uecesar.common.testing.FixedRandomProvider;
import com.uecesar.common.testing.SequentialIdGenerator;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CoreCommonTest {

    private static final byte[] PNG_SIGNATURE = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    @Test
    void uuidV7GeneratorProducesOrderedCanonicalUuids() {
        IdGenerator generator = new UuidV7Generator();
        UUID first = generator.newUuid();
        UUID second = generator.newUuid();

        assertEquals(36, first.toString().length());
        assertEquals(7, first.version());
        assertEquals(7, second.version());
        assertTrue(first.toString().compareTo(second.toString()) < 0);
    }

    @Test
    void sha256HashServiceMatchesCanonicalVector() {
        HashService hashService = new Sha256HashService();
        String hex = hashService.sha256HexText("abc");

        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex);
        assertTrue(hex.matches("^[0-9a-f]{64}$"));
    }

    @Test
    void base64CodecRoundTripsWithoutNewlinesOrPrefix() {
        Base64Codec codec = new StdBase64Codec();
        byte[] payload = "core-common-offline-payload-1234567890-abcdefghijklmnopqrstuvwxyz"
                .getBytes(StandardCharsets.UTF_8);

        String encoded = codec.encode(payload);
        assertFalse(encoded.contains("\n"));
        assertFalse(encoded.contains("\r"));
        assertFalse(encoded.startsWith("data:"));

        Result<byte[], CommonErrorCode> decoded = codec.decode(encoded);
        Result.Ok<byte[], CommonErrorCode> ok = assertInstanceOf(Result.Ok.class, decoded);
        assertArrayEquals(payload, ok.value());
    }

    @ParameterizedTest
    @ValueSource(strings = {"!!!invalid!!!", "data:image/png;base64,AAAA"})
    void base64CodecRejectsInvalidInput(String input) {
        Result<byte[], CommonErrorCode> decoded = new StdBase64Codec().decode(input);
        Result.Err<byte[], CommonErrorCode> err = assertInstanceOf(Result.Err.class, decoded);
        assertEquals(CommonErrorCode.INVALID_BASE64, err.code());
    }

    @Test
    void zxingQrCodeGeneratorCreatesValidPngOffline() {
        QrCodeGenerator generator = new ZxingQrCodeGenerator();
        Result<byte[], CommonErrorCode> result = generator.generatePng("https://core.local/verify/001", 128);
        Result.Ok<byte[], CommonErrorCode> ok = assertInstanceOf(Result.Ok.class, result);

        assertTrue(ok.value().length > PNG_SIGNATURE.length);
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            assertEquals(PNG_SIGNATURE[i], ok.value()[i]);
        }
    }

    @Test
    void qrGeneratorsRejectEmptyContentOrSmallSize() {
        for (QrCodeGenerator generator : new QrCodeGenerator[]{new ZxingQrCodeGenerator(), new FakeQrCodeGenerator()}) {
            Result.Err<byte[], CommonErrorCode> emptyErr = assertInstanceOf(
                    Result.Err.class, generator.generatePng("   ", 128));
            assertEquals(CommonErrorCode.QR_GENERATION_FAILED, emptyErr.code());

            Result.Err<byte[], CommonErrorCode> sizeErr = assertInstanceOf(
                    Result.Err.class, generator.generatePng("ok", 63));
            assertEquals(CommonErrorCode.QR_GENERATION_FAILED, sizeErr.code());
        }
    }

    @Test
    void apiResponseSerializesIsoTimestampAndOmitsNullData() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        Instant instant = Instant.parse("2026-12-20T17:00:00Z");

        String errorJson = mapper.writeValueAsString(ApiResponse.error(400, "Inválido", instant));
        assertTrue(errorJson.contains("\"timestamp\":\"2026-12-20T17:00:00Z\""));
        assertFalse(errorJson.contains("\"data\""));

        String okJson = mapper.writeValueAsString(ApiResponse.success(200, "OK", "valor", instant));
        assertTrue(okJson.contains("\"data\":\"valor\""));
    }

    @Test
    void testDoublesAndSystemProvidersWorkDeterministically() {
        FixedClock clock = new FixedClock(Instant.parse("2026-12-20T12:00:00Z"));
        assertEquals("2026-12-20", clock.todayIso());
        clock.advance(Duration.ofHours(13));
        assertEquals("2026-12-21", clock.todayIso());

        SequentialIdGenerator ids = new SequentialIdGenerator();
        assertEquals("00000000-0000-7000-8000-000000000001", ids.newUuid().toString());
        assertEquals("00000000-0000-7000-8000-000000000002", ids.newUuid().toString());

        assertEquals(new BigDecimal("0.42"), new FixedRandomProvider(new BigDecimal("0.42")).nextDecimal01());
        BigDecimal random = new SecureRandomProvider().nextDecimal01();
        assertTrue(random.compareTo(BigDecimal.ZERO) >= 0 && random.compareTo(BigDecimal.ONE) < 0);

        Clock systemClock = new SystemClock();
        assertTrue(systemClock.nowEpochMs() > 0);
        assertEquals(10, systemClock.todayIso().length());
    }
}
