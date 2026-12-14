package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.entity.RefreshToken;
import com.overcode250204.identityservice.entity.Tenant;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.exception.InvalidRefreshTokenException;
import com.overcode250204.identityservice.repository.RefreshTokenRepository;
import com.overcode250204.identityservice.repository.TenantRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.testutil.JwtTestKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import jakarta.persistence.EntityManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class AuthSessionIntegrationTest {
    @DynamicPropertySource
    static void jwtTestKeys(DynamicPropertyRegistry registry) {
        JwtTestKeys.registerIdentityServiceProperties(registry);
    }

    @Autowired AuthSessionService authSessionService;
    @Autowired JwtTokenService jwtTokenService;
    @Autowired TenantRepository tenantRepository;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired EntityManager entityManager;

    private User user;

    @BeforeEach
    void createUser() {
        UUID tenantId = UUID.randomUUID();
        tenantRepository.save(new Tenant(tenantId, "Session Test", "SESSION_" + tenantId.toString().substring(0, 8),
                "ACTIVE", OffsetDateTime.now()));
        user = userRepository.save(new User(UUID.randomUUID(), tenantId, "session-" + tenantId + "@example.test",
                "password-hash", "Session User", true, OffsetDateTime.now()));
    }

    @Test
    void persistsAndRotatesRefreshTokenThenRevokesFamilyOnReplay() throws Exception {
        var first = authSessionService.createSessionResponse(user, List.of("OWNER"), List.of("invoice:read"));
        RefreshToken firstRow = refreshTokenRepository.findById(hash(first.refreshToken())).orElseThrow();
        assertNotEquals(first.refreshToken(), firstRow.getTokenHash());
        assertNull(firstRow.getRevokedAt());

        var second = authSessionService.rotate(first.refreshToken());
        assertNotEquals(first.refreshToken(), second.refreshToken());
        String protectedHeader = new String(java.util.Base64.getUrlDecoder().decode(
                second.accessToken().split("\\.")[0]), StandardCharsets.UTF_8);
        assertTrue(protectedHeader.contains("\"alg\":\"RS256\""));
        assertTrue(protectedHeader.contains("\"kid\":\"identity-test-2026-01\""));
        AuthenticatedUser refreshedUser = jwtTokenService.parseToken(second.accessToken());
        assertEquals(user.getId(), refreshedUser.userId());
        RefreshToken consumed = refreshTokenRepository.findById(hash(first.refreshToken())).orElseThrow();
        RefreshToken replacement = refreshTokenRepository.findById(hash(second.refreshToken())).orElseThrow();
        assertNotNull(consumed.getRevokedAt());
        assertNull(replacement.getRevokedAt());
        assertEquals(firstRow.getFamilyId(), replacement.getFamilyId());
        assertEquals(firstRow.getFamilyId(), refreshedUser.sessionId());

        assertThrows(InvalidRefreshTokenException.class, () -> authSessionService.rotate(first.refreshToken()));
        entityManager.clear();
        RefreshToken revokedReplacement = refreshTokenRepository.findById(hash(second.refreshToken())).orElseThrow();
        assertNotNull(revokedReplacement.getRevokedAt());
    }

    @Test
    void logoutRevokesThePersistedRefreshSession() throws Exception {
        var issued = authSessionService.createSessionResponse(user, List.of("OWNER"), List.of());

        authSessionService.revoke(issued.refreshToken());
        entityManager.clear();

        RefreshToken row = refreshTokenRepository.findById(hash(issued.refreshToken())).orElseThrow();
        assertNotNull(row.getRevokedAt());
    }

    private static String hash(String raw) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(raw.getBytes(StandardCharsets.UTF_8)));
    }
}
