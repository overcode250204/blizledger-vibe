package com.overcode250204.apigatewayservice.filter;

import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;

/** Redis-backed tenant token bucket. It only trusts the signed identity emitted by AuthenticationFilter. */
@Component("RateLimit")
public class RateLimitFilter extends AbstractGatewayFilterFactory<RateLimitFilter.Config> {
    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final String IDENTITY_HEADER = "X-BizLedger-Identity";
    private static final String SCRIPT_TEXT = """
            local now = tonumber(ARGV[1])
            local capacity = tonumber(ARGV[2])
            local refill = tonumber(ARGV[3])
            local values = redis.call('HMGET', KEYS[1], 'tokens', 'updated')
            local tokens = tonumber(values[1]) or capacity
            local updated = tonumber(values[2]) or now
            if now > updated then
                tokens = math.min(capacity, tokens + ((now - updated) / 1000.0) * refill)
            end
            local allowed = 0
            if tokens >= 1.0 then
                allowed = 1
                tokens = tokens - 1.0
            end
            local retry = 0
            if allowed == 0 then
                retry = math.ceil((1.0 - tokens) / refill)
            end
            redis.call('HSET', KEYS[1], 'tokens', tokens, 'updated', now)
            redis.call('EXPIRE', KEYS[1], math.ceil(capacity / refill) + 3600)
            return tostring(allowed) .. '|' .. tostring(math.floor(tokens)) .. '|' .. tostring(retry)
            """;
    private static final DefaultRedisScript<String> TOKEN_BUCKET_SCRIPT = new DefaultRedisScript<>(SCRIPT_TEXT, String.class);

    private final ReactiveStringRedisTemplate redis;

    @Value("${bizledger.gateway.shared-secret:}")
    private String sharedSecret;

    @Value("${bizledger.gateway.rate-limit.capacity:10000}")
    private long capacity;

    @Value("${bizledger.gateway.rate-limit.refill-per-second:2.77}")
    private double refillPerSecond;

    public RateLimitFilter(ReactiveStringRedisTemplate redis) {
        super(Config.class);
        this.redis = redis;
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            GatewayIdentityContext identity;
            try {
                identity = GatewayIdentityContextSigner.verify(
                        exchange.getRequest().getHeaders().getFirst(IDENTITY_HEADER),
                        sharedSecret,
                        Instant.now());
            } catch (RuntimeException exception) {
                return complete(exchange, HttpStatus.UNAUTHORIZED);
            }

            if (capacity < 1 || refillPerSecond <= 0 || !Double.isFinite(refillPerSecond)) {
                log.error("Gateway tenant rate limit configuration is invalid");
                return complete(exchange, HttpStatus.SERVICE_UNAVAILABLE);
            }

            String key = "bizledger:gateway:rate-limit:tenant:" + identity.tenantId();
            return redis.execute(
                            TOKEN_BUCKET_SCRIPT,
                            List.of(key),
                            Long.toString(System.currentTimeMillis()),
                            Long.toString(capacity),
                            Double.toString(refillPerSecond))
                    .next()
                    .switchIfEmpty(Mono.error(new IllegalStateException("Redis rate limiter returned no decision")))
                    .onErrorResume(exception -> {
                        log.error("Distributed rate limiter unavailable; rejecting request", exception);
                        return Mono.just("ERROR");
                    })
                    .flatMap(decision -> "ERROR".equals(decision)
                            ? complete(exchange, HttpStatus.SERVICE_UNAVAILABLE)
                            : applyDecision(exchange, chain, decision));
        };
    }

    private Mono<Void> applyDecision(ServerWebExchange exchange,
                                     org.springframework.cloud.gateway.filter.GatewayFilterChain chain,
                                     String decision) {
        String[] fields = decision.split("\\|", -1);
        if (fields.length != 3) {
            return complete(exchange, HttpStatus.SERVICE_UNAVAILABLE);
        }
        try {
            boolean allowed = "1".equals(fields[0]);
            long remaining = Long.parseLong(fields[1]);
            long retryAfter = Long.parseLong(fields[2]);
            exchange.getResponse().getHeaders().set("X-RateLimit-Limit", Long.toString(capacity));
            exchange.getResponse().getHeaders().set("X-RateLimit-Remaining", Long.toString(remaining));
            if (!allowed) {
                exchange.getResponse().getHeaders().set("Retry-After", Long.toString(Math.max(1, retryAfter)));
                return complete(exchange, HttpStatus.TOO_MANY_REQUESTS);
            }
            return chain.filter(exchange);
        } catch (NumberFormatException exception) {
            log.error("Redis rate limiter returned an invalid decision");
            return complete(exchange, HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private Mono<Void> complete(ServerWebExchange exchange, HttpStatus status) {
        exchange.getResponse().setStatusCode(status);
        return exchange.getResponse().setComplete();
    }

    public static class Config { }
}
