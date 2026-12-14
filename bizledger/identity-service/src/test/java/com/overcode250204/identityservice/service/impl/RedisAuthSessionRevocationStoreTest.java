package com.overcode250204.identityservice.service.impl;

import com.overcode250204.common.security.AuthSessionKeys;
import com.overcode250204.identityservice.exception.AuthSessionRevocationUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RedisAuthSessionRevocationStoreTest {
    @Test
    @SuppressWarnings("unchecked")
    void writesAndReadsRevocationMarkerUsingSharedSessionKeyAndAccessTokenLifetime() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(values);
        UUID sessionId = UUID.randomUUID();
        Duration ttl = Duration.ofMinutes(62);
        String key = AuthSessionKeys.revokedSession(sessionId);
        when(redisTemplate.hasKey(key)).thenReturn(true);
        RedisAuthSessionRevocationStore store = new RedisAuthSessionRevocationStore(redisTemplate);

        store.revoke(sessionId, ttl);

        verify(values).set(key, "revoked", ttl);
        assertTrue(store.isRevoked(sessionId));
    }

    @Test
    void redisReadFailureIsReportedAsServiceUnavailable() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        UUID sessionId = UUID.randomUUID();
        when(redisTemplate.hasKey(AuthSessionKeys.revokedSession(sessionId)))
                .thenThrow(new DataAccessResourceFailureException("redis unavailable"));
        RedisAuthSessionRevocationStore store = new RedisAuthSessionRevocationStore(redisTemplate);

        AuthSessionRevocationUnavailableException exception = assertThrows(
                AuthSessionRevocationUnavailableException.class, () -> store.isRevoked(sessionId));

        assertEquals(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, exception.httpStatus());
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisWriteFailureIsReportedAsServiceUnavailable() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(values);
        UUID sessionId = UUID.randomUUID();
        Duration ttl = Duration.ofMinutes(62);
        doThrow(new DataAccessResourceFailureException("redis unavailable"))
                .when(values).set(AuthSessionKeys.revokedSession(sessionId), "revoked", ttl);
        RedisAuthSessionRevocationStore store = new RedisAuthSessionRevocationStore(redisTemplate);

        AuthSessionRevocationUnavailableException exception = assertThrows(
                AuthSessionRevocationUnavailableException.class, () -> store.revoke(sessionId, ttl));

        assertEquals(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, exception.httpStatus());
    }
}
