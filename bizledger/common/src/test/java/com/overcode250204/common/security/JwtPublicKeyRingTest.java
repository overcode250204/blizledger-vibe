package com.overcode250204.common.security;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtPublicKeyRingTest {
    @Test
    void selectsActiveAndPreviousKeysByKid() throws Exception {
        KeyPair oldKey = rsaKeyPair();
        KeyPair newKey = rsaKeyPair();
        JwtPublicKeyRing ring = ring(Map.of("old", oldKey, "new", newKey));

        assertEquals(newKey.getPublic(), ring.resolve(token("RS256", "new")));
        assertEquals(oldKey.getPublic(), ring.resolve(token("RS256", "old")));
    }

    @Test
    void rejectsUnknownKidAndMissingKid() throws Exception {
        KeyPair key = rsaKeyPair();
        JwtPublicKeyRing ring = ring(Map.of("known", key));
        assertThrows(IllegalArgumentException.class, () -> ring.resolve(token("RS256", "unknown")));
        assertThrows(IllegalArgumentException.class, () -> ring.resolve(tokenWithoutKid()));
    }

    @Test
    void rejectsUnsupportedAlgorithmEvenWhenHeaderNamesAKnownKey() throws Exception {
        KeyPair key = rsaKeyPair();
        JwtPublicKeyRing ring = ring(Map.of("known", key));
        String token = token("RS384", "known");
        assertThrows(IllegalArgumentException.class, () -> ring.resolve(token));
    }

    @Test
    void rejectsHs256HeaderAndMalformedJson() throws Exception {
        JwtPublicKeyRing ring = ring(Map.of("known", rsaKeyPair()));
        assertThrows(IllegalArgumentException.class, () -> ring.resolve(token("HS256", "known")));
        assertThrows(IllegalArgumentException.class, () -> ring.resolve("%%% .e30.signature"));
    }

    private static JwtPublicKeyRing ring(Map<String, KeyPair> pairs) throws Exception {
        Map<String, String> values = pairs.entrySet().stream().collect(java.util.stream.Collectors.toMap(
                Map.Entry::getKey,
                entry -> Base64.getEncoder().encodeToString(entry.getValue().getPublic().getEncoded())));
        return new JwtPublicKeyRing(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(values));
    }

    private static String token(String algorithm, String kid) {
        try {
            String header = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(
                    Map.of("alg", algorithm, "kid", kid));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(header.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                    + ".e30.c2lnbmF0dXJl";
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    private static String tokenWithoutKid() {
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"RS256\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return header + ".e30.c2lnbmF0dXJl";
    }

    private static KeyPair rsaKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }
}
