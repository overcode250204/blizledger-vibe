package com.overcode250204.identityservice.testutil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.identityservice.properties.JwtProperties;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;

public final class JwtTestKeys {
    public static final String ACTIVE_KID = "identity-test-2026-01";
    public static final KeyPair ACTIVE = generate();
    public static final String PUBLIC_KEYS_JSON = json(Map.of(ACTIVE_KID,
            Base64.getEncoder().encodeToString(ACTIVE.getPublic().getEncoded())));

    private JwtTestKeys() { }

    public static JwtProperties properties(String issuer, long accessMinutes, long refreshDays) {
        return propertiesWithPrevious(issuer, accessMinutes, refreshDays, Map.of());
    }

    public static void registerIdentityServiceProperties(DynamicPropertyRegistry registry) {
        registry.add("bizledger.jwt.active-kid", () -> ACTIVE_KID);
        registry.add("bizledger.jwt.private-key-pkcs8-base64",
                () -> Base64.getEncoder().encodeToString(ACTIVE.getPrivate().getEncoded()));
        registry.add("bizledger.jwt.public-keys-json", () -> PUBLIC_KEYS_JSON);
    }

    public static JwtProperties propertiesWithPrevious(String issuer, long accessMinutes, long refreshDays,
                                                        Map<String, KeyPair> previousKeys) {
        Map<String, String> publicKeys = new java.util.LinkedHashMap<>();
        previousKeys.forEach((kid, pair) -> publicKeys.put(kid,
                Base64.getEncoder().encodeToString(pair.getPublic().getEncoded())));
        publicKeys.put(ACTIVE_KID, Base64.getEncoder().encodeToString(ACTIVE.getPublic().getEncoded()));
        return new JwtProperties(issuer, ACTIVE_KID,
                Base64.getEncoder().encodeToString(ACTIVE.getPrivate().getEncoded()),
                json(publicKeys), accessMinutes, refreshDays);
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static String json(Map<String, String> values) {
        try {
            return new ObjectMapper().writeValueAsString(values);
        } catch (Exception ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }
}
