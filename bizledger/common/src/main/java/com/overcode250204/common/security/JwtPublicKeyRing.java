package com.overcode250204.common.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/** Public-only verification key set for first-party RS256 access tokens. */
public final class JwtPublicKeyRing {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, String>> KEY_MAP = new TypeReference<>() { };

    private final Map<String, PublicKey> keys;

    public JwtPublicKeyRing(String encodedKeysJson) {
        if (encodedKeysJson == null || encodedKeysJson.isBlank()) {
            throw new IllegalArgumentException("JWT public verification keys must be configured");
        }
        try {
            Map<String, String> encodedKeys = JSON.readValue(encodedKeysJson, KEY_MAP);
            if (encodedKeys.isEmpty()) {
                throw new IllegalArgumentException("At least one JWT public verification key is required");
            }
            Map<String, PublicKey> parsed = new LinkedHashMap<>();
            for (var entry : encodedKeys.entrySet()) {
                String kid = entry.getKey();
                if (kid == null || kid.isBlank() || kid.length() > 128 || entry.getValue() == null) {
                    throw new IllegalArgumentException("JWT public key entry has an invalid kid or value");
                }
                byte[] der = Base64.getDecoder().decode(entry.getValue());
                PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
                if (!(key instanceof RSAPublicKey rsaKey) || rsaKey.getModulus().bitLength() < 2048) {
                    throw new IllegalArgumentException("JWT verification keys must be RSA keys of at least 2048 bits");
                }
                parsed.put(kid, key);
            }
            this.keys = Map.copyOf(parsed);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("JWT public verification keys are malformed", ex);
        }
    }

    /** Selects a public key from the untrusted header, then callers must verify the token signature. */
    public PublicKey resolve(String compactToken) {
        String[] sections = compactToken == null ? new String[0] : compactToken.split("\\.", -1);
        if (sections.length != 3 || sections[0].isBlank() || sections[2].isBlank()) {
            throw new IllegalArgumentException("Malformed signed JWT");
        }
        try {
            byte[] headerBytes = Base64.getUrlDecoder().decode(sections[0]);
            Map<String, Object> header = JSON.readValue(headerBytes, new TypeReference<>() { });
            if (!"RS256".equals(header.get("alg"))) {
                throw new IllegalArgumentException("Unsupported JWT algorithm");
            }
            Object kidValue = header.get("kid");
            if (!(kidValue instanceof String kid) || kid.isBlank()) {
                throw new IllegalArgumentException("JWT kid is required");
            }
            PublicKey key = keys.get(kid);
            if (key == null) {
                throw new IllegalArgumentException("Unknown JWT kid");
            }
            return key;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Malformed JWT protected header", ex);
        }
    }

    public boolean contains(String kid) {
        return keys.containsKey(kid);
    }

    public PublicKey keyForKid(String kid) {
        PublicKey key = keys.get(kid);
        if (key == null) {
            throw new IllegalArgumentException("Unknown JWT kid");
        }
        return key;
    }

    public int size() {
        return keys.size();
    }
}
