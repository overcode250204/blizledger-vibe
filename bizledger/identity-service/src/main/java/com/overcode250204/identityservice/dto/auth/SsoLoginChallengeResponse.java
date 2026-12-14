package com.overcode250204.identityservice.dto.auth;

import java.time.OffsetDateTime;

public record SsoLoginChallengeResponse(
        String state,
        String nonce,
        OffsetDateTime expiresAt,
        String clientId,
        String authorizationUri,
        String redirectUri) {
}
