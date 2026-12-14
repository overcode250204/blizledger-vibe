package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.dto.auth.AuthResponse;
import com.overcode250204.identityservice.entity.RefreshToken;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.exception.InvalidRefreshTokenException;
import com.overcode250204.identityservice.properties.JwtProperties;
import com.overcode250204.identityservice.repository.RefreshTokenRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IJwtTokenService;
import com.overcode250204.identityservice.service.AuthSessionRevocationStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthSessionService {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String BEARER = "Bearer";

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final IJwtTokenService jwtTokenService;
    private final AuthSessionRevocationStore revocationStore;
    private final JwtProperties jwtProperties;

    @Transactional
    public AuthResponse createSessionResponse(User user, List<String> roles, List<String> permissions) {
        return createSessionResponse(user, roles, permissions, false);
    }

    @Transactional
    public AuthResponse createSessionResponse(User user, List<String> roles, List<String> permissions,
                                              boolean mfaVerified) {
        UUID familyId = UUID.randomUUID();
        if (revocationStore.isRevoked(familyId)) {
            throw new IllegalStateException("New authentication session is unexpectedly revoked");
        }
        OffsetDateTime now = OffsetDateTime.now();
        String refreshToken = newRawToken();
        refreshTokenRepository.save(new RefreshToken(hash(refreshToken), familyId, user.getId(),
                user.getTenantId(), now, now.plusDays(jwtProperties.refreshTokenExpirationDays()), mfaVerified));
        return response(user, roles, permissions, familyId, refreshToken);
    }

    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthResponse rotate(String rawToken) {
        OffsetDateTime now = OffsetDateTime.now();
        RefreshToken current = refreshTokenRepository.findByTokenHashForUpdate(hashOrReject(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);

        if (current.getRevokedAt() != null) {
            revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }
        if (!current.getExpiresAt().isAfter(now)) {
            revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }
        if (revocationStore.isRevoked(current.getFamilyId())) {
            refreshTokenRepository.revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }

        User user = userRepository.findByIdAndTenantId(current.getUserId(), current.getTenantId())
                .filter(User::isActive)
                .orElseGet(() -> {
                    revokeFamily(current.getFamilyId(), now);
                    throw new InvalidRefreshTokenException();
                });

        if (user.isMfaEnabled() && !current.isMfaVerified()) {
            revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }

        current.setRevokedAt(now);
        refreshTokenRepository.save(current);
        String nextRawToken = newRawToken();
        refreshTokenRepository.save(new RefreshToken(hash(nextRawToken), current.getFamilyId(),
                user.getId(), user.getTenantId(), now,
                now.plusDays(jwtProperties.refreshTokenExpirationDays()), current.isMfaVerified()));

        List<String> roles = userRoleRepository.findRoleCodesByUserId(user.getId());
        List<String> permissions = userRoleRepository.findPermissionCodesByUserId(user.getId());
        return response(user, roles, permissions, current.getFamilyId(), nextRawToken);
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHashForUpdate(hash(rawToken))
                .ifPresent(token -> revokeFamily(token.getFamilyId(), OffsetDateTime.now()));
    }

    @Transactional
    public void revokeAllForUser(UUID userId) {
        OffsetDateTime now = OffsetDateTime.now();
        refreshTokenRepository.findRecentFamilyIdsByUserId(userId,
                        now.minus(revocationTtl()))
                .forEach(familyId -> revocationStore.revoke(familyId, revocationTtl()));
        refreshTokenRepository.revokeAllForUser(userId, now);
    }

    private void revokeFamily(UUID familyId, OffsetDateTime revokedAt) {
        revocationStore.revoke(familyId, revocationTtl());
        refreshTokenRepository.revokeFamily(familyId, revokedAt);
    }

    private Duration revocationTtl() {
        return Duration.ofMinutes(Math.max(1, jwtProperties.accessTokenExpirationMinutes()) + 2);
    }

    private AuthResponse response(User user, List<String> roles, List<String> permissions,
                                  UUID sessionId, String rawRefreshToken) {
        String accessToken = jwtTokenService.generateAccessToken(user.getId(), user.getTenantId(),
                user.getEmail(), roles, permissions, sessionId);
        return new AuthResponse(accessToken, BEARER, user.getId(), user.getTenantId(), user.getEmail(),
                user.getFullName(), List.copyOf(roles), List.copyOf(permissions), rawRefreshToken);
    }

    private static String newRawToken() {
        byte[] random = new byte[32];
        SECURE_RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static String hashOrReject(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        return hash(rawToken);
    }

    private static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
