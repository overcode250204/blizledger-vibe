package com.overcode250204.identityservice.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.identityservice.entity.RefreshToken;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.exception.AuthSessionRevocationUnavailableException;
import com.overcode250204.identityservice.exception.InvalidRefreshTokenException;
import com.overcode250204.identityservice.properties.JwtProperties;
import com.overcode250204.identityservice.repository.RefreshTokenRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IJwtTokenService;
import com.overcode250204.identityservice.service.AuthSessionRevocationStore;
import com.overcode250204.identityservice.testutil.JwtTestKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthSessionServiceTest {
    private RefreshTokenRepository refreshTokenRepository;
    private UserRepository userRepository;
    private UserRoleRepository userRoleRepository;
    private IJwtTokenService jwtTokenService;
    private AuthSessionRevocationStore revocationStore;
    private AuthSessionService service;

    @BeforeEach
    void setUp() {
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        userRepository = mock(UserRepository.class);
        userRoleRepository = mock(UserRoleRepository.class);
        jwtTokenService = mock(IJwtTokenService.class);
        revocationStore = mock(AuthSessionRevocationStore.class);
        service = new AuthSessionService(refreshTokenRepository, userRepository, userRoleRepository,
                jwtTokenService, revocationStore,
                JwtTestKeys.properties("bizledger", 60, 7));
        when(jwtTokenService.generateAccessToken(any(), any(), anyString(), anyList(), anyList(), any(UUID.class)))
                .thenReturn("signed-access-token");
    }

    @Test
    void createsOpaqueRefreshTokenAndPersistsOnlyItsSha256Hash() throws Exception {
        User user = user();

        var response = service.createSessionResponse(user, List.of("OWNER"), List.of("invoice:read"));

        assertEquals(43, response.refreshToken().length());
        assertNotEquals(response.refreshToken(), hash(response.refreshToken()));
        var stored = org.mockito.ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(stored.capture());
        assertEquals(hash(response.refreshToken()), stored.getValue().getTokenHash());
        assertEquals(user.getId(), stored.getValue().getUserId());
        assertEquals(user.getTenantId(), stored.getValue().getTenantId());
        assertEquals("signed-access-token", response.accessToken());

        String json = new ObjectMapper().writeValueAsString(response);
        assertFalse(json.contains(response.refreshToken()));
        assertFalse(json.contains("refreshToken"));
    }

    @Test
    void rotatesRefreshTokenAndKeepsTokenFamily() {
        String oldRaw = "previous-refresh-secret";
        UUID familyId = UUID.randomUUID();
        User user = user();
        RefreshToken current = new RefreshToken(hash(oldRaw), familyId, user.getId(), user.getTenantId(),
                OffsetDateTime.now().minusMinutes(2), OffsetDateTime.now().plusDays(2));
        when(refreshTokenRepository.findByTokenHashForUpdate(hash(oldRaw))).thenReturn(Optional.of(current));
        when(userRepository.findByIdAndTenantId(user.getId(), user.getTenantId())).thenReturn(Optional.of(user));
        when(userRoleRepository.findRoleCodesByUserId(user.getId())).thenReturn(List.of("OWNER"));
        when(userRoleRepository.findPermissionCodesByUserId(user.getId())).thenReturn(List.of("invoice:read"));

        var response = service.rotate(oldRaw);

        assertNotEquals(oldRaw, response.refreshToken());
        assertEquals(43, response.refreshToken().length());
        assertNotNull(current.getRevokedAt());
        var saved = org.mockito.ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository, times(2)).save(saved.capture());
        RefreshToken replacement = saved.getAllValues().get(1);
        assertEquals(familyId, replacement.getFamilyId());
        assertEquals(hash(response.refreshToken()), replacement.getTokenHash());
    }

    @Test
    void replayedRefreshTokenIsRejectedAndRevokesItsWholeFamily() {
        String replayedRaw = "already-used-secret";
        UUID familyId = UUID.randomUUID();
        RefreshToken used = new RefreshToken(hash(replayedRaw), familyId, UUID.randomUUID(), UUID.randomUUID(),
                OffsetDateTime.now().minusMinutes(5), OffsetDateTime.now().plusDays(2));
        used.setRevokedAt(OffsetDateTime.now().minusMinutes(1));
        when(refreshTokenRepository.findByTokenHashForUpdate(hash(replayedRaw))).thenReturn(Optional.of(used));

        assertThrows(InvalidRefreshTokenException.class, () -> service.rotate(replayedRaw));
        verify(refreshTokenRepository).revokeFamily(eq(familyId), any(OffsetDateTime.class));
        verify(revocationStore).revoke(eq(familyId), any(java.time.Duration.class));
        verifyNoInteractions(userRepository, userRoleRepository);
    }

    @Test
    void expiredRefreshTokenIsRejectedAndRevokesItsFamily() {
        String expiredRaw = "expired-refresh-secret";
        UUID familyId = UUID.randomUUID();
        RefreshToken expired = new RefreshToken(hash(expiredRaw), familyId, UUID.randomUUID(), UUID.randomUUID(),
                OffsetDateTime.now().minusDays(3), OffsetDateTime.now().minusDays(1));
        when(refreshTokenRepository.findByTokenHashForUpdate(hash(expiredRaw))).thenReturn(Optional.of(expired));

        assertThrows(InvalidRefreshTokenException.class, () -> service.rotate(expiredRaw));
        verify(refreshTokenRepository).revokeFamily(eq(familyId), any(OffsetDateTime.class));
        verify(revocationStore).revoke(eq(familyId), any(java.time.Duration.class));
    }

    @Test
    void refreshRejectsFamilyAlreadyRevokedAtGatewayAndPersistsDatabaseRevocation() {
        String raw = "refresh-from-revoked-family";
        UUID familyId = UUID.randomUUID();
        RefreshToken current = new RefreshToken(hash(raw), familyId, UUID.randomUUID(), UUID.randomUUID(),
                OffsetDateTime.now().minusMinutes(2), OffsetDateTime.now().plusDays(2));
        when(refreshTokenRepository.findByTokenHashForUpdate(hash(raw))).thenReturn(Optional.of(current));
        when(revocationStore.isRevoked(familyId)).thenReturn(true);

        assertThrows(InvalidRefreshTokenException.class, () -> service.rotate(raw));

        verify(refreshTokenRepository).revokeFamily(eq(familyId), any(OffsetDateTime.class));
        verifyNoInteractions(userRepository, userRoleRepository);
    }

    @Test
    void missingRefreshTokenIsRejectedWithoutDatabaseLookup() {
        assertThrows(InvalidRefreshTokenException.class, () -> service.rotate(" "));
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    void loginFailsBeforeCreatingSessionWhenRedisRevocationStoreIsUnavailable() {
        when(revocationStore.isRevoked(any(UUID.class)))
                .thenThrow(new AuthSessionRevocationUnavailableException(
                        new org.springframework.dao.DataAccessResourceFailureException("redis unavailable")));

        assertThrows(AuthSessionRevocationUnavailableException.class,
                () -> service.createSessionResponse(user(), List.of("OWNER"), List.of()));
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    void revokingAllUserSessionsMarksRecentAccessTokensThenRevokesRefreshRows() {
        UUID userId = UUID.randomUUID();
        UUID recentFamily = UUID.randomUUID();
        when(refreshTokenRepository.findRecentFamilyIdsByUserId(eq(userId), any(OffsetDateTime.class)))
                .thenReturn(List.of(recentFamily));

        service.revokeAllForUser(userId);

        verify(revocationStore).revoke(eq(recentFamily), eq(java.time.Duration.ofMinutes(62)));
        verify(refreshTokenRepository).revokeAllForUser(eq(userId), any(OffsetDateTime.class));
    }

    @Test
    void logoutMarksSessionFamilyRevokedInSharedStoreBeforeDatabaseUpdate() {
        String raw = "logout-refresh-secret";
        UUID familyId = UUID.randomUUID();
        RefreshToken stored = new RefreshToken(hash(raw), familyId, UUID.randomUUID(), UUID.randomUUID(),
                OffsetDateTime.now().minusMinutes(2), OffsetDateTime.now().plusDays(2));
        when(refreshTokenRepository.findByTokenHashForUpdate(hash(raw))).thenReturn(Optional.of(stored));

        service.revoke(raw);

        org.mockito.InOrder order = inOrder(revocationStore, refreshTokenRepository);
        order.verify(revocationStore).revoke(eq(familyId), any(java.time.Duration.class));
        order.verify(refreshTokenRepository).revokeFamily(eq(familyId), any(OffsetDateTime.class));
    }

    private static User user() {
        return new User(UUID.randomUUID(), UUID.randomUUID(), "owner@example.test", "hash", "Owner", true,
                OffsetDateTime.now().minusDays(1));
    }

    private static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
