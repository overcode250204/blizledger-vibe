package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.testutil.JwtTestKeys;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;

import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtTokenServiceTest {
    @Test
    void generatedAccessTokenHasRequiredClaimsAndRs256SignatureWithKid() {
        JwtTokenService service = new JwtTokenService(JwtTestKeys.properties("bizledger", 60, 7));
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        String token = service.generateAccessToken(userId, tenantId, "user@example.test",
                List.of("ADMIN"), List.of("invoice:read"));
        var parsed = Jwts.parser()
                .verifyWith(JwtTestKeys.ACTIVE.getPublic())
                .build()
                .parseSignedClaims(token);
        AuthenticatedUser authenticatedUser = service.parseToken(token);

        assertEquals("RS256", parsed.getHeader().getAlgorithm());
        assertEquals(JwtTestKeys.ACTIVE_KID, parsed.getHeader().getKeyId());
        assertEquals("bizledger", parsed.getPayload().getIssuer());
        assertEquals(Set.of("bizledger-api"), parsed.getPayload().getAudience());
        assertEquals(userId, authenticatedUser.userId());
        assertEquals(tenantId, authenticatedUser.tenantId());
        assertNotNull(authenticatedUser.sessionId());
        assertEquals(authenticatedUser.sessionId().toString(), parsed.getPayload().get("sid", String.class));
    }

    @Test
    void rejectsTokenWithUnexpectedAudience() {
        JwtTokenService service = new JwtTokenService(JwtTestKeys.properties("bizledger", 60, 7));
        String userId = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .issuer("bizledger")
                .audience().add("other-api").and()
                .subject(userId)
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .claim("userId", userId)
                .claim("tenantId", UUID.randomUUID().toString())
                .claim("email", "user@example.test")
                .claim("roles", List.of())
                .claim("permissions", List.of())
                .claim("sid", UUID.randomUUID().toString())
                .header().keyId(JwtTestKeys.ACTIVE_KID).and()
                .signWith(JwtTestKeys.ACTIVE.getPrivate(), Jwts.SIG.RS256)
                .compact();

        assertThrows(io.jsonwebtoken.JwtException.class, () -> service.parseToken(token));
    }

    @Test
    void acceptsPreviousRs256KeyDuringRotationAndSignsNewTokensWithActiveKid() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var oldKey = generator.generateKeyPair();
        JwtTokenService service = new JwtTokenService(JwtTestKeys.propertiesWithPrevious(
                "bizledger", 60, 7, Map.of("identity-test-2025-12", oldKey)));
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String previousToken = Jwts.builder().header().keyId("identity-test-2025-12").and()
                .issuer("bizledger").audience().add("bizledger-api").and().subject(userId.toString())
                .issuedAt(Date.from(Instant.now())).expiration(Date.from(Instant.now().plusSeconds(300)))
                .claim("userId", userId.toString()).claim("tenantId", tenantId.toString())
                .claim("email", "user@example.test").claim("roles", List.of("ADMIN"))
                .claim("permissions", List.of("invoice:read")).claim("sid", sessionId.toString())
                .signWith(oldKey.getPrivate(), Jwts.SIG.RS256).compact();
        assertEquals(userId, service.parseToken(previousToken).userId());

        String currentToken = service.generateAccessToken(userId, tenantId, "user@example.test",
                List.of("ADMIN"), List.of("invoice:read"), sessionId);
        var parsedCurrent = Jwts.parser().verifyWith(JwtTestKeys.ACTIVE.getPublic()).build()
                .parseSignedClaims(currentToken);
        assertEquals(JwtTestKeys.ACTIVE_KID, parsedCurrent.getHeader().getKeyId());
        assertEquals("RS256", parsedCurrent.getHeader().getAlgorithm());
    }

    @Test
    void rejectsPreviouslyIssuedHs256AccessTokenAfterCutover() {
        JwtTokenService service = new JwtTokenService(JwtTestKeys.properties("bizledger", 60, 7));
        var hmacKey = io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                "legacy-hs256-test-secret-at-least-32-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String legacyToken = Jwts.builder().issuer("bizledger").audience().add("bizledger-api").and()
                .subject(UUID.randomUUID().toString()).expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(hmacKey, Jwts.SIG.HS256).compact();
        assertThrows(IllegalArgumentException.class, () -> service.parseToken(legacyToken));
    }
}
