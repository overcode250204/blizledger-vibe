package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.properties.JwtProperties;
import com.overcode250204.identityservice.service.IJwtTokenService;
import com.overcode250204.common.security.JwtPublicKeyRing;
import com.overcode250204.identityservice.security.JwtSigningKey;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.springframework.stereotype.Service;

import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Service
public class JwtTokenService implements IJwtTokenService {
    private final JwtProperties jwtProperties;
    private final PrivateKey signingKey;
    private final JwtPublicKeyRing verificationKeys;

    public JwtTokenService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
        this.verificationKeys = new JwtPublicKeyRing(jwtProperties.publicKeysJson());
        if (jwtProperties.activeKid() == null || jwtProperties.activeKid().isBlank()
                || !verificationKeys.contains(jwtProperties.activeKid())) {
            throw new IllegalArgumentException("Active JWT kid must identify a configured public key");
        }
        this.signingKey = JwtSigningKey.parsePkcs8Base64(jwtProperties.privateKeyPkcs8Base64());
        PublicKey activePublicKey = verificationKeys.keyForKid(jwtProperties.activeKid());
        JwtSigningKey.requireMatchingPair(signingKey, activePublicKey);
    }

    public String generateAccessToken(
            UUID userId,
            UUID tenantId,
            String email,
            List<String> roles,
            List<String> permissions
    ) {
        return generateAccessToken(userId, tenantId, email, roles, permissions, UUID.randomUUID());
    }

    @Override
    public String generateAccessToken(
            UUID userId,
            UUID tenantId,
            String email,
            List<String> roles,
            List<String> permissions,
            UUID sessionId
    ) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(jwtProperties.accessTokenExpirationMinutes() * 60);

        return Jwts.builder()
                .issuer(jwtProperties.issuer())
                .audience().add("bizledger-api").and()
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .claim("userId", userId.toString())
                .claim("tenantId", tenantId.toString())
                .claim("email", email)
                .claim("roles", roles)
                .claim("permissions", permissions)
                .claim("sid", sessionId.toString())
                .header().keyId(jwtProperties.activeKid()).and()
                .signWith(signingKey, Jwts.SIG.RS256)
                .compact();
    }

    public AuthenticatedUser parseToken(String token) {
        PublicKey verificationKey = verificationKeys.resolve(token);
        Claims claims = Jwts.parser()
                .verifyWith(verificationKey)
                .requireIssuer(jwtProperties.issuer())
                .requireAudience("bizledger-api")
                .build()
                .parseSignedClaims(token)
                .getPayload();

        if (claims.getExpiration() == null || claims.getIssuedAt() == null) {
            throw new IllegalArgumentException("JWT expiration and issued-at claims are required");
        }
        String userIdClaim = requiredString(claims, "userId");
        if (!userIdClaim.equals(claims.getSubject())) {
            throw new IllegalArgumentException("JWT subject must match userId");
        }
        UUID userId = UUID.fromString(userIdClaim);
        UUID tenantId = UUID.fromString(requiredString(claims, "tenantId"));
        String email = requiredString(claims, "email");
        UUID sessionId = UUID.fromString(requiredString(claims, "sid"));

        List<String> roles = requiredStringList(claims, "roles");
        List<String> permissions = requiredStringList(claims, "permissions");

        return new AuthenticatedUser(userId, tenantId, email, roles, permissions, sessionId);
    }

    private static String requiredString(Claims claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("Required JWT claim is missing: " + name);
        }
        return text;
    }

    private static List<String> requiredStringList(Claims claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof List<?> values) || values.stream().anyMatch(item -> !(item instanceof String))) {
            throw new IllegalArgumentException("Required JWT list claim is invalid: " + name);
        }
        return values.stream().map(String.class::cast).toList();
    }

}
