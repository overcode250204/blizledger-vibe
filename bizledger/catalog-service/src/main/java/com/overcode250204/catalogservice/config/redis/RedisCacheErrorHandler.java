package com.overcode250204.catalogservice.config.redis;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class RedisCacheErrorHandler implements CacheErrorHandler {
    @Override
    public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
        log.warn("Redis cache read failed; using the database path cache={} failureType={}",
                cache.getName(), exception.getClass().getSimpleName());
    }

    @Override
    public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
        log.warn("Redis cache write failed; database result remains authoritative cache={} failureType={}",
                cache.getName(), exception.getClass().getSimpleName());
    }

    @Override
    public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
        log.error("Redis cache eviction failed; refusing mutation to avoid serving stale tenant data cache={} failureType={}",
                cache.getName(), exception.getClass().getSimpleName());
        throw exception;
    }

    @Override
    public void handleCacheClearError(RuntimeException exception, Cache cache) {
        log.error("Redis cache clear failed cache={} failureType={}",
                cache.getName(), exception.getClass().getSimpleName());
        throw exception;
    }
}
