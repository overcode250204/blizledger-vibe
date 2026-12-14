package com.overcode250204.apigatewayservice.filter;

import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import com.overcode250204.common.security.AuthSessionKeys;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.*;

class AuthenticationFilterTest {
    private static final String JWT_KID = "gateway-test-2026-01";
    private static final KeyPair JWT_KEY = rsaKeyPair();
    private static final KeyPair PREVIOUS_JWT_KEY = rsaKeyPair();
    private static final String PUBLIC_KEYS_JSON = publicKeysJson(Map.of(
            JWT_KID, JWT_KEY,
            "gateway-test-2025-12", PREVIOUS_JWT_KEY));
    private static final String GATEWAY_SECRET = "gateway-test-shared-secret-32-bytes-minimum";

    @Test
    void validatesJwtAndReplacesClientIdentityHeadersWithSignedContext() {
        AuthenticationFilter filter = configuredFilter();
        String userId = UUID.randomUUID().toString();
        String tenantId = UUID.randomUUID().toString();
        String sessionId = UUID.randomUUID().toString();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + token(userId, tenantId, true, sessionId))
                        .header("X-User-Id", "attacker-user")
                        .header("X-Tenant-Id", UUID.randomUUID().toString())
                        .header("X-Roles", "ADMIN")
                        .header("X-BizLedger-Identity", "forged")
                        .build());
        AtomicReference<org.springframework.web.server.ServerWebExchange> forwarded = new AtomicReference<>();

        StepVerifier.create(filter.apply(new AuthenticationFilter.Config()).filter(exchange, next -> {
            forwarded.set(next);
            return Mono.empty();
        })).verifyComplete();

        assertNotNull(forwarded.get());
        assertEquals(userId, forwarded.get().getRequest().getHeaders().getFirst("X-User-Id"));
        assertEquals(tenantId, forwarded.get().getRequest().getHeaders().getFirst("X-Tenant-Id"));
        GatewayIdentityContext identity = GatewayIdentityContextSigner.verify(
                forwarded.get().getRequest().getHeaders().getFirst("X-BizLedger-Identity"), GATEWAY_SECRET,
                Instant.now());
        assertEquals(userId, identity.userId());
        assertEquals(List.of("ADMIN"), identity.roles());
        verify(redisTemplate(filter)).hasKey(AuthSessionKeys.revokedSession(UUID.fromString(sessionId)));
    }

    @Test
    void rejectsTokenWithoutExpectedAudience() {
        AuthenticationFilter filter = configuredFilter();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + token(UUID.randomUUID().toString(),
                                UUID.randomUUID().toString(), false, UUID.randomUUID().toString()))
                        .build());

        StepVerifier.create(filter.apply(new AuthenticationFilter.Config()).filter(exchange, next -> Mono.empty()))
                .verifyComplete();

        assertEquals(org.springframework.http.HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void rejectsUnknownKidAndUnsupportedHs256Algorithm() {
        AuthenticationFilter filter = configuredFilter();
        String userId = UUID.randomUUID().toString();
        String tenantId = UUID.randomUUID().toString();
        String sessionId = UUID.randomUUID().toString();

        assertUnauthorized(filter, token(userId, tenantId, true, sessionId, JWT_KEY, "unknown"));
        String legacyHs256 = Jwts.builder().header().keyId(JWT_KID).and()
                .issuer("bizledger").subject(userId).audience().add("bizledger-api").and()
                .claim("userId", userId).claim("tenantId", tenantId).claim("email", "user@example.test")
                .claim("roles", List.of()).claim("permissions", List.of()).claim("sid", sessionId)
                .issuedAt(Date.from(Instant.now())).expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                        "legacy-hs256-test-secret-at-least-32-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                        Jwts.SIG.HS256).compact();
        assertUnauthorized(filter, legacyHs256);
    }

    @Test
    void rejectsInvalidSignatureExpiredAndWrongIssuerTokens() {
        AuthenticationFilter filter = configuredFilter();
        String userId = UUID.randomUUID().toString();
        String tenantId = UUID.randomUUID().toString();
        String sessionId = UUID.randomUUID().toString();
        assertUnauthorized(filter, token(userId, tenantId, true, sessionId, PREVIOUS_JWT_KEY, JWT_KID));
        assertUnauthorized(filter, token(userId, tenantId, true, sessionId, JWT_KEY, JWT_KID,
                "bizledger", Instant.now().minusSeconds(600)));
        assertUnauthorized(filter, token(userId, tenantId, true, sessionId, JWT_KEY, JWT_KID,
                "wrong-issuer", Instant.now().plusSeconds(300)));
    }

    @Test
    void acceptsPreviousKeyDuringControlledRotation() {
        AuthenticationFilter filter = configuredFilter();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + token(UUID.randomUUID().toString(),
                                UUID.randomUUID().toString(), true, UUID.randomUUID().toString(),
                                PREVIOUS_JWT_KEY, "gateway-test-2025-12"))
                        .build());
        AtomicReference<org.springframework.web.server.ServerWebExchange> forwarded = new AtomicReference<>();

        StepVerifier.create(filter.apply(new AuthenticationFilter.Config()).filter(exchange, next -> {
            forwarded.set(next);
            return Mono.empty();
        })).verifyComplete();

        assertNotNull(forwarded.get());
    }

    @Test
    void rejectsRevokedSessionBeforeForwardingRequest() {
        AuthenticationFilter filter = configuredFilter();
        String sessionId = UUID.randomUUID().toString();
        when(redisTemplate(filter).hasKey(AuthSessionKeys.revokedSession(UUID.fromString(sessionId))))
                .thenReturn(Mono.just(true));
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + token(UUID.randomUUID().toString(),
                                UUID.randomUUID().toString(), true, sessionId))
                        .build());

        StepVerifier.create(filter.apply(new AuthenticationFilter.Config()).filter(exchange, next -> {
            throw new AssertionError("A revoked session must not reach downstream services");
        })).verifyComplete();

        assertEquals(org.springframework.http.HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void failsClosedWithServiceUnavailableWhenRedisCannotCheckRevocation() {
        AuthenticationFilter filter = configuredFilter();
        String sessionId = UUID.randomUUID().toString();
        when(redisTemplate(filter).hasKey(AuthSessionKeys.revokedSession(UUID.fromString(sessionId))))
                .thenReturn(Mono.error(new IllegalStateException("redis unavailable")));
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/invoices")
                        .header("Authorization", "Bearer " + token(UUID.randomUUID().toString(),
                                UUID.randomUUID().toString(), true, sessionId))
                        .build());

        StepVerifier.create(filter.apply(new AuthenticationFilter.Config()).filter(exchange, next -> Mono.empty()))
                .verifyComplete();

        assertEquals(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, exchange.getResponse().getStatusCode());
    }

    private AuthenticationFilter configuredFilter() {
        AuthenticationFilter filter = new AuthenticationFilter();
        ReflectionTestUtils.setField(filter, "verificationKeys",
                new com.overcode250204.common.security.JwtPublicKeyRing(PUBLIC_KEYS_JSON));
        ReflectionTestUtils.setField(filter, "issuer", "bizledger");
        ReflectionTestUtils.setField(filter, "gatewaySharedSecret", GATEWAY_SECRET);
        ReactiveStringRedisTemplate redisTemplate = mock(ReactiveStringRedisTemplate.class);
        when(redisTemplate.hasKey(anyString())).thenReturn(Mono.just(false));
        ReflectionTestUtils.setField(filter, "redisTemplate", redisTemplate);
        return filter;
    }

    private ReactiveStringRedisTemplate redisTemplate(AuthenticationFilter filter) {
        return (ReactiveStringRedisTemplate) ReflectionTestUtils.getField(filter, "redisTemplate");
    }

    private String token(String userId, String tenantId, boolean validAudience) {
        return token(userId, tenantId, validAudience, UUID.randomUUID().toString());
    }

    private String token(String userId, String tenantId, boolean validAudience, String sessionId) {
        return token(userId, tenantId, validAudience, sessionId, JWT_KEY, JWT_KID);
    }

    private String token(String userId, String tenantId, boolean validAudience, String sessionId,
                         KeyPair keyPair, String kid) {
        return token(userId, tenantId, validAudience, sessionId, keyPair, kid, "bizledger",
                Instant.now().plusSeconds(300));
    }

    private String token(String userId, String tenantId, boolean validAudience, String sessionId,
                         KeyPair keyPair, String kid, String tokenIssuer, Instant expiration) {
        var builder = Jwts.builder()
                .issuer(tokenIssuer)
                .subject(userId)
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(expiration))
                .claim("userId", userId)
                .claim("tenantId", tenantId)
                .claim("email", "user@example.test")
                .claim("roles", List.of("ADMIN"))
                .claim("permissions", List.of("invoice:read"));
        builder.claim("sid", sessionId);
        if (validAudience) {
            builder.audience().add("bizledger-api").and();
        }
        return builder.header().keyId(kid).and().signWith(keyPair.getPrivate(), Jwts.SIG.RS256).compact();
    }

    private void assertUnauthorized(AuthenticationFilter filter, String token) {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/invoices").header("Authorization", "Bearer " + token).build());
        StepVerifier.create(filter.apply(new AuthenticationFilter.Config()).filter(exchange, next -> {
            throw new AssertionError("Invalid JWT must not reach a downstream service");
        })).verifyComplete();
        assertEquals(org.springframework.http.HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    private static KeyPair rsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static String publicKeysJson(Map<String, KeyPair> pairs) {
        try {
            Map<String, String> values = pairs.entrySet().stream().collect(java.util.stream.Collectors.toMap(
                    Map.Entry::getKey,
                    entry -> Base64.getEncoder().encodeToString(entry.getValue().getPublic().getEncoded())));
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(values);
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
