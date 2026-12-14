package com.overcode250204.identityservice.service.impl;

import com.overcode250204.common.security.AuthSessionKeys;
import com.overcode250204.identityservice.exception.AuthSessionRevocationUnavailableException;
import com.overcode250204.identityservice.service.AuthSessionRevocationStore;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "bizledger.auth.revocation-cache", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisAuthSessionRevocationStore implements AuthSessionRevocationStore {
    private final StringRedisTemplate redisTemplate;

    @Override
    public void revoke(UUID sessionId, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(AuthSessionKeys.revokedSession(sessionId), "revoked", ttl);
        } catch (DataAccessException unavailable) {
            throw new AuthSessionRevocationUnavailableException(unavailable);
        }
    }

    @Override
    public boolean isRevoked(UUID sessionId) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(AuthSessionKeys.revokedSession(sessionId)));
        } catch (DataAccessException unavailable) {
            throw new AuthSessionRevocationUnavailableException(unavailable);
        }
    }
}
