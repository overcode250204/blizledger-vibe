package com.overcode250204.common.security;

import java.util.UUID;

public final class AuthSessionKeys {
    private static final String REVOKED_SESSION_PREFIX = "bizledger:auth:revoked:";

    private AuthSessionKeys() {
    }

    public static String revokedSession(UUID sessionId) {
        return REVOKED_SESSION_PREFIX + sessionId;
    }
}
