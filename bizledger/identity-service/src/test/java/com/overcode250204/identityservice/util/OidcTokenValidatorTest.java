package com.overcode250204.identityservice.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.identityservice.properties.SsoProviderProperties;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OidcTokenValidatorTest {
    private static final String PROVIDER = "sso-google";
    private static final String ISSUER = "https://accounts.google.com";
    private static final String AUDIENCE = "bizledger-test-client";
    private static final String SUBJECT = "subject-123";
    private static final String NONCE = "server-issued-random-nonce";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private KeyPair trustedKeyPair;
    private HttpServer jwksServer;
    private final AtomicBoolean delayJwksResponse = new AtomicBoolean(false);
    private final AtomicInteger jwksRequestCount = new AtomicInteger();
    private volatile byte[] jwksResponse;
    private OidcTokenValidator validator;
    private String jwksUri;

    @BeforeEach
    void setUp() throws Exception {
        trustedKeyPair = generateKeyPair();
        jwksResponse = jwks("trusted-key", (RSAPublicKey) trustedKeyPair.getPublic());
        jwksServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        jwksServer.createContext("/jwks", exchange -> {
            jwksRequestCount.incrementAndGet();
            if (delayJwksResponse.get()) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] body = jwksResponse;
            try {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (IOException ignored) {
                // A timeout test intentionally closes the client side before this response is written.
            } finally {
                exchange.close();
            }
        });
        jwksServer.start();

        jwksUri = "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/jwks";
        SsoProviderProperties properties = new SsoProviderProperties();
        SsoProviderProperties.Provider provider = new SsoProviderProperties.Provider();
        provider.setEnabled(true);
        provider.setIssuer(ISSUER);
        provider.setAudience(AUDIENCE);
        provider.setJwksUri(jwksUri);
        properties.setProviders(Map.of(PROVIDER, provider));
        validator = new OidcTokenValidator(properties, Clock.systemUTC(), Duration.ofMillis(100));
    }

    @AfterEach
    void tearDown() {
        if (jwksServer != null) {
            jwksServer.stop(0);
        }
    }

    @Test
    void acceptsSignedTokenWithConfiguredIssuerAudienceAndNonce() throws Exception {
        Map<String, Object> claims = validator.parseAndValidateToken(
                PROVIDER, signedToken(trustedKeyPair, "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60)), NONCE);

        assertEquals(SUBJECT, claims.get("sub"));
        assertEquals("user@example.test", claims.get("email"));
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        String token = signedToken(
                trustedKeyPair, "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().minusSeconds(10));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void rejectsForgedSignature() throws Exception {
        String forged = signedToken(
                generateKeyPair(), "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, forged, NONCE));
    }

    @Test
    void rejectsTokenWithoutKeyId() throws Exception {
        String token = signedToken(
                trustedKeyPair, null, ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void rejectsUnknownKeyId() throws Exception {
        String token = signedToken(
                trustedKeyPair, "unknown-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void rejectsWrongIssuer() throws Exception {
        String token = signedToken(
                trustedKeyPair, "trusted-key", "https://attacker.example", AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void rejectsWrongAudience() throws Exception {
        String token = signedToken(
                trustedKeyPair, "trusted-key", ISSUER, "other-client", NONCE, Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void rejectsWrongNonce() throws Exception {
        String token = signedToken(
                trustedKeyPair, "trusted-key", ISSUER, AUDIENCE, "different-nonce", Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void rejectsWhenJwksRequestTimesOut() throws Exception {
        delayJwksResponse.set(true);
        String token = signedToken(
                trustedKeyPair, "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void refreshesJwksWhenProviderRotatesKeyWithSameKeyId() throws Exception {
        String oldToken = signedToken(
                trustedKeyPair, "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));
        validator.parseAndValidateToken(PROVIDER, oldToken, NONCE);

        KeyPair rotatedKeyPair = generateKeyPair();
        jwksResponse = jwks("trusted-key", (RSAPublicKey) rotatedKeyPair.getPublic());
        String rotatedToken = signedToken(
                rotatedKeyPair, "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertEquals(SUBJECT,
                validator.parseAndValidateToken(PROVIDER, rotatedToken, NONCE).get("sub"));
    }

    @Test
    void rejectsMalformedToken() {
        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, "not-a-jwt", NONCE));
    }

    @Test
    void rejectsTokenMissingRequiredEmailClaim() throws Exception {
        String token = Jwts.builder()
                .issuer(ISSUER)
                .subject(SUBJECT)
                .issuedAt(Date.from(Instant.now().minusSeconds(1)))
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .claim("aud", AUDIENCE)
                .claim("email_verified", true)
                .claim("nonce", NONCE)
                .header().keyId("trusted-key").and()
                .signWith(trustedKeyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, token, NONCE));
    }

    @Test
    void refreshesJwksWhenProviderRotatesToANewKeyId() throws Exception {
        String oldToken = signedToken(
                trustedKeyPair, "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));
        validator.parseAndValidateToken(PROVIDER, oldToken, NONCE);

        KeyPair rotatedKeyPair = generateKeyPair();
        jwksResponse = jwks("rotated-key", (RSAPublicKey) rotatedKeyPair.getPublic());
        String rotatedToken = signedToken(
                rotatedKeyPair, "rotated-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertEquals(SUBJECT,
                validator.parseAndValidateToken(PROVIDER, rotatedToken, NONCE).get("sub"));
    }

    @Test
    void rateLimitsForcedJwksRefreshesForRepeatedInvalidSignatures() throws Exception {
        String validToken = signedToken(
                trustedKeyPair, "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));
        validator.parseAndValidateToken(PROVIDER, validToken, NONCE);
        String forgedToken = signedToken(
                generateKeyPair(), "trusted-key", ISSUER, AUDIENCE, NONCE, Instant.now().plusSeconds(60));

        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, forgedToken, NONCE));
        int countAfterFirstForcedRefresh = jwksRequestCount.get();
        assertThrows(RuntimeException.class,
                () -> validator.parseAndValidateToken(PROVIDER, forgedToken, NONCE));

        assertEquals(countAfterFirstForcedRefresh, jwksRequestCount.get());
    }

    private KeyPair generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private String signedToken(
            KeyPair signingKey,
            String kid,
            String issuer,
            String audience,
            String nonce,
            Instant expiresAt) {
        var builder = Jwts.builder()
                .issuer(issuer)
                .subject(SUBJECT)
                .issuedAt(Date.from(Instant.now().minusSeconds(1)))
                .expiration(Date.from(expiresAt))
                .claim("aud", audience)
                .claim("email", "user@example.test")
                .claim("email_verified", true)
                .claim("nonce", nonce);
        if (kid != null) {
            builder.header().keyId(kid).and();
        }
        return builder.signWith(signingKey.getPrivate(), Jwts.SIG.RS256).compact();
    }

    private byte[] jwks(String kid, RSAPublicKey publicKey) throws Exception {
        return objectMapper.writeValueAsBytes(Map.of(
                "keys",
                new Object[]{
                        Map.of(
                                "kid", kid,
                                "kty", "RSA",
                                "use", "sig",
                                "alg", "RS256",
                                "n", base64Url(publicKey.getModulus()),
                                "e", base64Url(publicKey.getPublicExponent()))
                }));
    }

    private String base64Url(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
