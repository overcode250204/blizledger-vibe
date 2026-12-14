package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.dto.auth.AuthResponse;
import com.overcode250204.identityservice.entity.MfaLoginChallenge;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.repository.MfaLoginChallengeRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.impl.AuthSessionService;
import com.overcode250204.identityservice.util.TotpUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MfaLoginChallengeService {
    private static final int MAX_CHALLENGE_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final MfaLoginChallengeRepository challengeRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final AuthSessionService authSessionService;
    private final MfaSecretCrypto secretCrypto;

    @Value("${bizledger.mfa.challenge-ttl-seconds:300}")
    private long challengeTtlSeconds;

    @Value("${bizledger.mfa.failed-attempt-limit:5}")
    private int failedAttemptLimit;

    @Value("${bizledger.mfa.lock-duration-minutes:15}")
    private long lockDurationMinutes;

    @Transactional
    public AuthResponse issue(User user) {
        OffsetDateTime now = OffsetDateTime.now();
        challengeRepository.deleteExpiredBefore(now);
        byte[] tokenBytes = new byte[32];
        RANDOM.nextBytes(tokenBytes);
        String challengeToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        OffsetDateTime expiresAt = now.plusSeconds(Math.max(60, challengeTtlSeconds));

        MfaLoginChallenge challenge = new MfaLoginChallenge();
        challenge.setId(UUID.randomUUID());
        challenge.setChallengeHash(hash(challengeToken));
        challenge.setUserId(user.getId());
        challenge.setTenantId(user.getTenantId());
        challenge.setCreatedAt(now);
        challenge.setExpiresAt(expiresAt);
        challenge.setFailedAttempts(0);
        challengeRepository.save(challenge);
        return AuthResponse.mfaChallenge(challengeToken, expiresAt);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResponse verify(String challengeToken, String code) {
        if (challengeToken == null || challengeToken.length() != 43) {
            throw new BadCredentialsException("Invalid or expired MFA challenge");
        }
        OffsetDateTime now = OffsetDateTime.now();
        MfaLoginChallenge challenge = challengeRepository.findByHashForUpdate(hash(challengeToken))
                .orElseThrow(() -> new BadCredentialsException("Invalid or expired MFA challenge"));
        if (challenge.getConsumedAt() != null || !challenge.getExpiresAt().isAfter(now)
                || challenge.getFailedAttempts() >= MAX_CHALLENGE_ATTEMPTS) {
            challenge.setConsumedAt(challenge.getConsumedAt() == null ? now : challenge.getConsumedAt());
            throw new BadCredentialsException("Invalid or expired MFA challenge");
        }

        User user = userRepository.findByIdAndTenantIdForUpdate(challenge.getUserId(), challenge.getTenantId())
                .filter(User::isActive)
                .filter(User::isMfaEnabled)
                .orElseThrow(() -> new BadCredentialsException("Invalid or expired MFA challenge"));
        if (user.getMfaSecret() == null) {
            throw new BadCredentialsException("Invalid or expired MFA challenge");
        }
        ensureNotLocked(user, now);
        String secret = secretCrypto.decrypt(user.getMfaSecret());
        if (!secretCrypto.isEncrypted(user.getMfaSecret())) {
            user.setMfaSecret(secretCrypto.encrypt(secret));
        }
        Long matchedCounter = TotpUtil.matchingCounter(secret, code, System.currentTimeMillis());
        if (matchedCounter == null || (user.getMfaLastUsedCounter() != null
                && matchedCounter <= user.getMfaLastUsedCounter())) {
            recordFailure(user, challenge, now);
            throw new BadCredentialsException("Invalid or expired MFA challenge");
        }

        challenge.setConsumedAt(now);
        user.setMfaLastUsedCounter(matchedCounter);
        user.setMfaFailedAttempts(0);
        user.setMfaLockedUntil(null);
        user.setLastLoginAt(now);
        challengeRepository.save(challenge);
        userRepository.save(user);
        List<String> roles = userRoleRepository.findRoleCodesByUserId(user.getId());
        List<String> permissions = userRoleRepository.findPermissionCodesByUserId(user.getId());
        return authSessionService.createSessionResponse(user, roles, permissions, true);
    }

    private void ensureNotLocked(User user, OffsetDateTime now) {
        if (user.getMfaLockedUntil() != null && user.getMfaLockedUntil().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "MFA verification is temporarily locked");
        }
        if (user.getMfaLockedUntil() != null && !user.getMfaLockedUntil().isAfter(now)) {
            user.setMfaLockedUntil(null);
            user.setMfaFailedAttempts(0);
        }
    }

    private void recordFailure(User user, MfaLoginChallenge challenge, OffsetDateTime now) {
        challenge.setFailedAttempts(challenge.getFailedAttempts() + 1);
        if (challenge.getFailedAttempts() >= MAX_CHALLENGE_ATTEMPTS) challenge.setConsumedAt(now);
        user.setMfaFailedAttempts(user.getMfaFailedAttempts() + 1);
        if (user.getMfaFailedAttempts() >= Math.max(1, failedAttemptLimit)) {
            user.setMfaLockedUntil(now.plusMinutes(Math.max(1, lockDurationMinutes)));
        }
        challengeRepository.save(challenge);
        userRepository.save(user);
    }

    private String hash(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
