package com.overcode250204.apigatewayservice.filter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import com.overcode250204.common.security.GatewayIdentityContext;
import com.overcode250204.common.security.GatewayIdentityContextSigner;
import com.overcode250204.common.security.AuthSessionKeys;
import com.overcode250204.common.security.JwtPublicKeyRing;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.time.Duration;

/**
 * AuthenticationFilter — per-route GatewayFilter
 * ───────────────────────────────────────────────
 * Applied only to protected routes (configured in YAML: "-
 * AuthenticationFilter").
 *
 * Responsibilities:
 * 1. Validate JWT Bearer token (signature, expiry).
 * 2. Extract identity claims: userId, tenantId, roles, permissions.
 * 3. Inject identity context headers downstream so each service does NOT need
 * to parse JWT.
 * 4. Forward X-Trace-Id (set by LoggingFilter) to maintain tracing continuity.
 *
 * Services downstream should trust these headers because only the gateway can
 * set them.
 * Identity headers: X-User-Id, X-Tenant-Id, X-Roles, X-Permissions, X-Trace-Id.
 *
 * Interview note:
 * "We apply a Zero Trust Gateway pattern: each downstream service reads its
 * user context
 * from trusted internal headers rather than re-parsing the JWT. This keeps
 * security logic
 * centralized in one place and reduces JWT parsing overhead across the fleet."
 */
@Component
public class AuthenticationFilter extends AbstractGatewayFilterFactory<AuthenticationFilter.Config> {

    private static final Logger log = LoggerFactory.getLogger(AuthenticationFilter.class);

    @Value("${jwt.public-keys-json:}")
    private String publicKeysJson;

    private JwtPublicKeyRing verificationKeys;

    @Value("${jwt.issuer:bizledger}")
    private String issuer;

    @Value("${bizledger.gateway.shared-secret:}")
    private String gatewaySharedSecret;

    @Value("${bizledger.gateway.api-key-validation-url:http://localhost:8081/internal/auth/api-keys/validate}")
    private String apiKeyValidationUrl;

    private final WebClient webClient = WebClient.builder().build();

    @Autowired
    private ReactiveStringRedisTemplate redisTemplate;

    public AuthenticationFilter() {
        super(Config.class);
    }

    public static class Config {
    }

    @PostConstruct
    void initializeVerificationKeys() {
        this.verificationKeys = new JwtPublicKeyRing(publicKeysJson);
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {

            ServerHttpRequest request = exchange.getRequest();
            String traceId = request.getHeaders().getFirst(LoggingFilter.TRACE_ID_HEADER);


            if ("OPTIONS".equals(exchange.getRequest().getMethod().name())) {
                return chain.filter(exchange);
            }

            // ── 1. Require Authorization header ──────────────────────────────
            if (!request.getHeaders().containsKey(HttpHeaders.AUTHORIZATION)) {
                String hubToken = request.getPath().value().endsWith("/hubs/notifications")
                        ? request.getQueryParams().getFirst("access_token")
                        : null;
                if (hubToken != null && !hubToken.isBlank()) {
                    request = request.mutate().header(HttpHeaders.AUTHORIZATION, "Bearer " + hubToken).build();
                    exchange = exchange.mutate().request(request).build();
                }
            }

            String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
            String apiKeyHeader = request.getHeaders().getFirst("X-API-Key");
            if (apiKeyHeader != null || (authHeader != null && authHeader.startsWith("ApiKey "))) {
                if (apiKeyHeader != null && authHeader != null) {
                    return onError(exchange, HttpStatus.UNAUTHORIZED);
                }
                String presentedKey = apiKeyHeader != null ? apiKeyHeader : authHeader.substring("ApiKey ".length());
                return authenticateApiKey(presentedKey, exchange, chain, traceId);
            }

            if (!request.getHeaders().containsKey(HttpHeaders.AUTHORIZATION)) {
                log.warn("Missing Authorization header | traceId={} path={}",
                        traceId, request.getPath().value());
                return onError(exchange, HttpStatus.UNAUTHORIZED);
            }

            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                log.warn("Invalid Authorization scheme | traceId={}", traceId);
                return onError(exchange, HttpStatus.UNAUTHORIZED);
            }

            String token = authHeader.substring(7);

            // ── 2. Parse and validate JWT ─────────────────────────────────────
            try {
                Claims claims = Jwts.parser()
                        .verifyWith(verificationKeys.resolve(token))
                        .requireIssuer(issuer)
                        .requireAudience("bizledger-api")
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();

                String userId = claims.get("userId", String.class);
                String tenantId = claims.get("tenantId", String.class);
                String email = claims.get("email", String.class);
                String sessionIdClaim = claims.get("sid", String.class);
                if (claims.getExpiration() == null || claims.getIssuedAt() == null
                        || userId == null || tenantId == null || !userId.equals(claims.getSubject())
                        || email == null || email.isBlank() || !isUuid(userId) || !isUuid(tenantId)
                        || !isUuid(sessionIdClaim)) {
                    return onError(exchange, HttpStatus.UNAUTHORIZED);
                }
                if (gatewaySharedSecret == null
                        || gatewaySharedSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
                    log.error("Gateway shared identity secret is not configured");
                    return onError(exchange, HttpStatus.SERVICE_UNAVAILABLE);
                }

                List<String> roles = readStringClaims(claims.get("roles", Object.class));
                List<String> permissions = readStringClaims(claims.get("permissions", Object.class));
                UUID sessionId = UUID.fromString(sessionIdClaim);
                GatewayIdentityContext identity = new GatewayIdentityContext(userId, tenantId, email,
                        roles, permissions, Instant.now().getEpochSecond());
                String signedIdentity = GatewayIdentityContextSigner.sign(identity, gatewaySharedSecret);
                final ServerHttpRequest verifiedRequest = request;
                final ServerWebExchange verifiedExchange = exchange;
                return redisTemplate.hasKey(AuthSessionKeys.revokedSession(sessionId))
                        .flatMap(revoked -> {
                            if (Boolean.TRUE.equals(revoked)) {
                                log.warn("Revoked access session | traceId={} userId={}", traceId, userId);
                                return onError(verifiedExchange, HttpStatus.UNAUTHORIZED);
                            }
                            log.debug("JWT and session validated | traceId={} userId={} tenantId={}",
                                    traceId, userId, tenantId);
                            ServerHttpRequest mutatedRequest = verifiedRequest.mutate()
                                    .headers(headers -> {
                                        headers.remove(LoggingFilter.USER_ID_HEADER);
                                        headers.remove(LoggingFilter.TENANT_ID_HEADER);
                                        headers.remove("X-Roles");
                                        headers.remove("X-Permissions");
                                        headers.remove("X-BizLedger-Identity");
                                        headers.set(LoggingFilter.USER_ID_HEADER, userId);
                                        headers.set(LoggingFilter.TENANT_ID_HEADER, tenantId);
                                        headers.set("X-Roles", String.join(",", roles));
                                        headers.set("X-Permissions", String.join(",", permissions));
                                        headers.set("X-BizLedger-Identity", signedIdentity);
                                        if (traceId != null && !traceId.isBlank()) {
                                            headers.set(LoggingFilter.TRACE_ID_HEADER, traceId);
                                        }
                                    })
                                    .build();
                            return chain.filter(verifiedExchange.mutate().request(mutatedRequest).build());
                        })
                        .onErrorResume(redisFailure -> {
                            log.error("Session revocation store unavailable | traceId={}", traceId, redisFailure);
                            return onError(verifiedExchange, HttpStatus.SERVICE_UNAVAILABLE);
                        });

            } catch (Exception e) {
                log.warn("JWT validation failed | traceId={} reason={}", traceId, e.getMessage());
                return onError(exchange, HttpStatus.UNAUTHORIZED);
            }
        };
    }

    private Mono<Void> onError(ServerWebExchange exchange, HttpStatus status) {
        exchange.getResponse().setStatusCode(status);
        return exchange.getResponse().setComplete();
    }

    private Mono<Void> authenticateApiKey(String apiKey, ServerWebExchange exchange,
                                          org.springframework.cloud.gateway.filter.GatewayFilterChain chain,
                                          String traceId) {
        if (apiKey == null || apiKey.isBlank() || apiKey.length() > 128) {
            return onError(exchange, HttpStatus.UNAUTHORIZED);
        }
        if (gatewaySharedSecret == null
                || gatewaySharedSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            log.error("Gateway shared identity secret is not configured");
            return onError(exchange, HttpStatus.SERVICE_UNAVAILABLE);
        }
        return webClient.post()
                .uri(apiKeyValidationUrl)
                .header("X-BizLedger-Gateway-Internal", gatewaySharedSecret)
                .bodyValue(new ApiKeyValidationRequest(apiKey))
                .retrieve()
                .bodyToMono(ApiKeyValidationResponse.class)
                .timeout(Duration.ofSeconds(3))
                .flatMap(apiKeyIdentity -> {
                    if (apiKeyIdentity == null || apiKeyIdentity.userId() == null || apiKeyIdentity.tenantId() == null
                            || apiKeyIdentity.email() == null || apiKeyIdentity.email().isBlank()
                            || apiKeyIdentity.permissions() == null || apiKeyIdentity.permissions().isEmpty()
                            || apiKeyIdentity.permissions().size() > 100) {
                        return onError(exchange, HttpStatus.UNAUTHORIZED);
                    }
                    List<String> permissions = apiKeyIdentity.permissions();
                    if (permissions.stream().anyMatch(permission -> permission == null || permission.isBlank()
                            || permission.length() > 128 || permission.contains(","))) {
                        return onError(exchange, HttpStatus.UNAUTHORIZED);
                    }
                    String userId = apiKeyIdentity.userId().toString();
                    String tenantId = apiKeyIdentity.tenantId().toString();
                    GatewayIdentityContext identity = new GatewayIdentityContext(userId, tenantId,
                            apiKeyIdentity.email(), List.of("API_KEY"), permissions, Instant.now().getEpochSecond());
                    String signedIdentity = GatewayIdentityContextSigner.sign(identity, gatewaySharedSecret);
                    ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                            .headers(headers -> {
                                headers.remove(HttpHeaders.AUTHORIZATION);
                                headers.remove("X-API-Key");
                                headers.remove(LoggingFilter.USER_ID_HEADER);
                                headers.remove(LoggingFilter.TENANT_ID_HEADER);
                                headers.remove("X-Roles");
                                headers.remove("X-Permissions");
                                headers.remove("X-BizLedger-Identity");
                                headers.set(LoggingFilter.USER_ID_HEADER, userId);
                                headers.set(LoggingFilter.TENANT_ID_HEADER, tenantId);
                                headers.set("X-Roles", "API_KEY");
                                headers.set("X-Permissions", String.join(",", permissions));
                                headers.set("X-BizLedger-Identity", signedIdentity);
                                if (traceId != null && !traceId.isBlank()) {
                                    headers.set(LoggingFilter.TRACE_ID_HEADER, traceId);
                                }
                            })
                            .build();
                    return chain.filter(exchange.mutate().request(mutatedRequest).build());
                })
                .onErrorResume(WebClientResponseException.class, error -> {
                    if (error.getStatusCode().is4xxClientError()) {
                        return onError(exchange, HttpStatus.UNAUTHORIZED);
                    }
                    log.error("API key validation service failed | traceId={} status={}",
                            traceId, error.getStatusCode().value());
                    return onError(exchange, HttpStatus.SERVICE_UNAVAILABLE);
                })
                .onErrorResume(WebClientRequestException.class, error -> {
                    log.error("API key validation service unavailable | traceId={}", traceId, error);
                    return onError(exchange, HttpStatus.SERVICE_UNAVAILABLE);
                })
                .onErrorResume(java.util.concurrent.TimeoutException.class,
                        error -> onError(exchange, HttpStatus.SERVICE_UNAVAILABLE));
    }

    private List<String> readStringClaims(Object claim) {
        if (!(claim instanceof List<?> values) || values.size() > 100) {
            throw new IllegalArgumentException("Invalid authorization claims");
        }
        return values.stream().map(value -> {
            if (!(value instanceof String string) || string.isBlank() || string.length() > 128
                    || string.contains(",")) {
                throw new IllegalArgumentException("Invalid authorization claims");
            }
            return string;
        }).toList();
    }

    private boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
