package com.overcode250204.identityservice.dto.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record AuthResponse(String accessToken,
                           String tokenType,
                           UUID userId,
                           UUID tenantId,
                           String email,
                           String fullName,
                           List<String> roles,
                           List<String> permissions,
                           @JsonIgnore String refreshToken,
                           boolean mfaRequired,
                           String mfaChallengeId,
                           OffsetDateTime mfaExpiresAt) {
    public AuthResponse(String accessToken, String tokenType, UUID userId, UUID tenantId,
                        String email, String fullName, List<String> roles, List<String> permissions) {
        this(accessToken, tokenType, userId, tenantId, email, fullName, roles, permissions, null, false, null, null);
    }

    public AuthResponse(String accessToken, String tokenType, UUID userId, UUID tenantId,
                        String email, String fullName, List<String> roles, List<String> permissions,
                        String refreshToken) {
        this(accessToken, tokenType, userId, tenantId, email, fullName, roles, permissions,
                refreshToken, false, null, null);
    }

    public static AuthResponse mfaChallenge(String challengeId, OffsetDateTime expiresAt) {
        return new AuthResponse(null, null, null, null, null, null, List.of(), List.of(),
                null, true, challengeId, expiresAt);
    }
}
