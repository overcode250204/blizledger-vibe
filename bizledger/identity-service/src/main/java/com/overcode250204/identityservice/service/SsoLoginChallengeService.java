package com.overcode250204.identityservice.service;

import com.overcode250204.identityservice.dto.auth.SsoLoginChallengeResponse;
import com.overcode250204.identityservice.entity.SsoLoginChallenge;
import com.overcode250204.identityservice.exception.InvalidSsoChallengeException;
import com.overcode250204.identityservice.properties.SsoProviderProperties;
import com.overcode250204.identityservice.repository.SsoLoginChallengeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SsoLoginChallengeService {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32;
    private static final long CHALLENGE_LIFETIME_SECONDS = 300;

    private final SsoLoginChallengeRepository repository;
    private final SsoProviderProperties providerProperties;

    @Transactional
    public SsoLoginChallengeResponse issue(String providerId) {
        SsoProviderProperties.Provider provider = providerProperties.requireCodeFlowProvider(providerId);
        String state = randomToken();
        String nonce = randomToken();
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusSeconds(CHALLENGE_LIFETIME_SECONDS);

        repository.save(new SsoLoginChallenge(
                UUID.randomUUID(),
                providerId,
                sha256(state),
                sha256(nonce),
                now,
                expiresAt,
                null));

        return new SsoLoginChallengeResponse(state, nonce, expiresAt,
                provider.getAudience(), provider.getAuthorizationUri(), provider.getRedirectUri());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void consume(String providerId, String state, String nonce) {
        if (state == null || state.isBlank() || nonce == null || nonce.isBlank()) {
            throw new InvalidSsoChallengeException();
        }
        OffsetDateTime now = OffsetDateTime.now();
        int consumed = repository.consumeChallenge(providerId, sha256(state), sha256(nonce), now);
        if (consumed != 1) {
            throw new InvalidSsoChallengeException();
        }
    }

    private String randomToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
