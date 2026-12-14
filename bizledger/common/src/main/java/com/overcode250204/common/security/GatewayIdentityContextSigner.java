package com.overcode250204.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

public final class GatewayIdentityContextSigner {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final int MINIMUM_SECRET_BYTES = 32;
    private static final int MAXIMUM_CLAIMS = 100;

    private GatewayIdentityContextSigner() { }

    public static String sign(GatewayIdentityContext context, String secret) {
        validateSecret(secret);
        validateContext(context);
        try {
            String payload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(MAPPER.writeValueAsBytes(context));
            return payload + "." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac(payload, secret));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to sign gateway identity context", exception);
        }
    }

    public static GatewayIdentityContext verify(String token, String secret, Instant now) {
        validateSecret(secret);
        if (token == null || token.length() > 16_384) {
            throw new IllegalArgumentException("Invalid gateway identity context");
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("Invalid gateway identity context");
        }
        try {
            byte[] suppliedMac = Base64.getUrlDecoder().decode(parts[1]);
            if (!MessageDigest.isEqual(mac(parts[0], secret), suppliedMac)) {
                throw new IllegalArgumentException("Invalid gateway identity context signature");
            }
            GatewayIdentityContext context = MAPPER.readValue(
                    Base64.getUrlDecoder().decode(parts[0]), GatewayIdentityContext.class);
            validateContext(context);
            if (context.issuedAtEpochSecond() < now.minusSeconds(60).getEpochSecond()
                    || context.issuedAtEpochSecond() > now.plusSeconds(5).getEpochSecond()) {
                throw new IllegalArgumentException("Expired gateway identity context");
            }
            return context;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid gateway identity context", exception);
        }
    }

    private static byte[] mac(String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
        return mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII));
    }

    private static void validateSecret(String secret) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MINIMUM_SECRET_BYTES) {
            throw new IllegalStateException("Gateway shared secret must be at least 32 bytes");
        }
    }

    private static void validateContext(GatewayIdentityContext context) {
        if (context == null || !isUuid(context.userId()) || !isUuid(context.tenantId())
                || context.email() == null || context.email().isBlank() || context.email().length() > 320
                || context.issuedAtEpochSecond() <= 0) {
            throw new IllegalArgumentException("Invalid gateway identity context");
        }
        validateClaims(context.roles());
        validateClaims(context.permissions());
    }

    private static void validateClaims(List<String> claims) {
        if (claims == null || claims.size() > MAXIMUM_CLAIMS
                || claims.stream().anyMatch(value -> value == null || value.isBlank()
                || value.length() > 128 || value.contains(","))) {
            throw new IllegalArgumentException("Invalid gateway identity claims");
        }
    }

    private static boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
