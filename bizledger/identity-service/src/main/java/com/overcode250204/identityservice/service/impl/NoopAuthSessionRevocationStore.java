package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.service.AuthSessionRevocationStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

@Component
@ConditionalOnProperty(prefix = "bizledger.auth.revocation-cache", name = "enabled", havingValue = "false")
public class NoopAuthSessionRevocationStore implements AuthSessionRevocationStore {
    @Override
    public void revoke(UUID sessionId, Duration ttl) {
    }

    @Override
    public boolean isRevoked(UUID sessionId) {
        return false;
    }
}
