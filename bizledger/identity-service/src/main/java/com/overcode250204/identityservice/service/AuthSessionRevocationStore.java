package com.overcode250204.identityservice.service;

import java.time.Duration;
import java.util.UUID;

public interface AuthSessionRevocationStore {
    void revoke(UUID sessionId, Duration ttl);

    boolean isRevoked(UUID sessionId);
}
