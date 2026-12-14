package com.overcode250204.common.security;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GatewayIdentityContextSignerTest {
    private static final String SECRET = "gateway-test-shared-secret-32-bytes-minimum";

    @Test
    void signsAndVerifiesIdentityContext() {
        GatewayIdentityContext expected = context(Instant.now().getEpochSecond());

        GatewayIdentityContext actual = GatewayIdentityContextSigner.verify(
                GatewayIdentityContextSigner.sign(expected, SECRET), SECRET, Instant.now());

        assertEquals(expected, actual);
    }

    @Test
    void rejectsTamperedPayload() {
        String signed = GatewayIdentityContextSigner.sign(context(Instant.now().getEpochSecond()), SECRET);
        String tampered = (signed.charAt(0) == 'A' ? "B" : "A") + signed.substring(1);

        assertThrows(IllegalArgumentException.class,
                () -> GatewayIdentityContextSigner.verify(tampered, SECRET, Instant.now()));
    }

    @Test
    void rejectsExpiredIdentityContext() {
        String signed = GatewayIdentityContextSigner.sign(
                context(Instant.now().minusSeconds(61).getEpochSecond()), SECRET);

        assertThrows(IllegalArgumentException.class,
                () -> GatewayIdentityContextSigner.verify(signed, SECRET, Instant.now()));
    }

    @Test
    void rejectsWeakSharedSecret() {
        assertThrows(IllegalStateException.class,
                () -> GatewayIdentityContextSigner.sign(context(Instant.now().getEpochSecond()), "short"));
    }

    private GatewayIdentityContext context(long issuedAt) {
        return new GatewayIdentityContext(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                "user@example.test", List.of("ADMIN"), List.of("invoice:read"), issuedAt);
    }
}
