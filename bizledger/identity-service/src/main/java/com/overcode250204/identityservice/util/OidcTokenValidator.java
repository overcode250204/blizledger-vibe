package com.overcode250204.identityservice.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.identityservice.exception.InvalidOidcTokenException;
import com.overcode250204.identityservice.properties.SsoProviderProperties;
import com.overcode250204.identityservice.properties.SsoProviderProperties.Provider;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.SignatureException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
public class OidcTokenValidator {
    private static final String REQUIRED_ALGORITHM = "RS256";
    private static final int MAX_JWKS_BYTES = 1_048_576;
    private static final int MAX_JWKS_KEYS = 100;
    private static final int MIN_RSA_KEY_BITS = 2048;
    private static final Duration JWKS_CACHE_TTL = Duration.ofMinutes(5);
    private static final Duration JWKS_FORCED_REFRESH_COOLDOWN = Duration.ofSeconds(15);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SsoProviderProperties providerProperties;
    private final HttpClient httpClient;
    private final Clock clock;
    private final Duration requestTimeout;
    private final Map<String, CachedJwks> jwksCache = new ConcurrentHashMap<>();
    private final Map<String, Instant> nextForcedRefreshAt = new ConcurrentHashMap<>();

    @Autowired
    public OidcTokenValidator(SsoProviderProperties providerProperties) {
        this(providerProperties, Clock.systemUTC(), Duration.ofSeconds(3));
    }

    OidcTokenValidator(SsoProviderProperties providerProperties, Clock clock, Duration requestTimeout) {
        this.providerProperties = providerProperties;
        this.clock = clock;
        this.requestTimeout = requestTimeout;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(requestTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public boolean isProviderEnabled(String providerId) {
        return providerProperties.isEnabled(providerId);
    }

    public Map<String, Object> parseAndValidateToken(String providerId, String idToken, String expectedNonce) {
        if (idToken == null || idToken.isBlank()) {
            throw new IllegalArgumentException("OIDC ID token is required");
        }
        if (expectedNonce == null || expectedNonce.isBlank()) {
            throw new IllegalArgumentException("OIDC nonce is required");
        }

        Provider provider = providerProperties.requireEnabledProvider(providerId);
        String kid = readAndValidateHeader(idToken);
        PublicKey publicKey = getPublicKey(providerId, provider, kid, false);
        Claims claims;
        try {
            claims = parseSignedClaims(idToken, publicKey, provider);
        } catch (SignatureException firstSignatureFailure) {
            // Refresh the provider's JWKS once so a legitimate key rotation does not require a restart.
            jwksCache.remove(providerId);
            PublicKey refreshedKey = getPublicKey(providerId, provider, kid, true);
            try {
                claims = parseSignedClaims(idToken, refreshedKey, provider);
            } catch (Exception exception) {
                throw invalidToken();
            }
        } catch (Exception exception) {
            throw invalidToken();
        }

        validateRequiredClaims(claims, provider, expectedNonce);
        return claims;
    }

    private String readAndValidateHeader(String token) {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || parts[2].isBlank()) {
            throw invalidToken();
        }
        try {
            byte[] headerBytes = Base64.getUrlDecoder().decode(parts[0]);
            if (headerBytes.length > 8192) {
                throw invalidToken();
            }
            Map<?, ?> header = objectMapper.readValue(headerBytes, Map.class);
            if (!REQUIRED_ALGORITHM.equals(header.get("alg"))) {
                throw invalidToken();
            }
            Object kidValue = header.get("kid");
            if (!(kidValue instanceof String kid) || kid.isBlank() || kid.length() > 256) {
                throw invalidToken();
            }
            return kid;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw invalidToken();
        }
    }

    private Claims parseSignedClaims(String token, PublicKey key, Provider provider) {
        if (!(key instanceof RSAPublicKey rsaPublicKey) || rsaPublicKey.getModulus().bitLength() < MIN_RSA_KEY_BITS) {
            throw invalidToken();
        }
        return Jwts.parser()
                .verifyWith(rsaPublicKey)
                .requireIssuer(provider.getIssuer())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private void validateRequiredClaims(Claims claims, Provider provider, String expectedNonce) {
        Date expiration = claims.getExpiration();
        Date issuedAt = claims.getIssuedAt();
        String subject = claims.getSubject();
        String email = claims.get("email", String.class);
        Boolean emailVerified = claims.get("email_verified", Boolean.class);

        if (expiration == null || issuedAt == null || subject == null || subject.isBlank()
                || email == null || email.isBlank() || !Boolean.TRUE.equals(emailVerified)) {
            throw invalidToken();
        }

        Instant now = clock.instant();
        if (!expiration.toInstant().isAfter(now) || issuedAt.toInstant().isAfter(now.plusSeconds(60))) {
            throw invalidToken();
        }

        Object audienceClaim = claims.get("aud");
        if (!provider.getIssuer().equals(claims.getIssuer())
                || !containsAudience(audienceClaim, provider.getAudience())
                || !validAuthorizedParty(claims, audienceClaim, provider.getAudience())) {
            throw invalidToken();
        }

        String tokenNonce = claims.get("nonce", String.class);
        if (tokenNonce == null || !MessageDigest.isEqual(
                tokenNonce.getBytes(StandardCharsets.UTF_8),
                expectedNonce.getBytes(StandardCharsets.UTF_8))) {
            throw invalidToken();
        }
    }

    private boolean containsAudience(Object audienceClaim, String expectedAudience) {
        if (audienceClaim instanceof String audience) {
            return expectedAudience.equals(audience);
        }
        if (audienceClaim instanceof Collection<?> audiences) {
            return audiences.stream().anyMatch(expectedAudience::equals);
        }
        return false;
    }

    private boolean validAuthorizedParty(Claims claims, Object audienceClaim, String expectedAudience) {
        String authorizedParty = claims.get("azp", String.class);
        if (authorizedParty != null && !expectedAudience.equals(authorizedParty)) {
            return false;
        }
        return !(audienceClaim instanceof Collection<?> audiences && audiences.size() > 1)
                || expectedAudience.equals(authorizedParty);
    }

    private PublicKey getPublicKey(String providerId, Provider provider, String kid, boolean forceRefresh) {
        if (!forceRefresh) {
            CachedJwks cached = jwksCache.get(providerId);
            if (cached != null && cached.expiresAt().isAfter(clock.instant())) {
                PublicKey key = cached.keys().get(kid);
                if (key != null) {
                    return key;
                }
                // A provider may rotate to a new kid before the current cache expires.
                // Refresh on a cache miss, but rate-limit forced refreshes by provider so
                // random attacker-controlled kid values cannot amplify outbound JWKS traffic.
                if (!beginForcedRefresh(providerId, clock.instant())) {
                    throw invalidToken();
                }
                jwksCache.remove(providerId, cached);
            }
        } else if (forceRefresh && !beginForcedRefresh(providerId, clock.instant())) {
            throw invalidToken();
        }

        URI jwksUri = validateJwksUri(provider.getJwksUri());
        try {
            HttpRequest request = HttpRequest.newBuilder(jwksUri)
                    .timeout(requestTimeout)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw invalidToken();
            }
            byte[] jwksBytes;
            try (InputStream body = response.body()) {
                jwksBytes = body.readNBytes(MAX_JWKS_BYTES + 1);
            }
            if (jwksBytes.length > MAX_JWKS_BYTES) {
                throw invalidToken();
            }

            Map<?, ?> jwks = objectMapper.readValue(jwksBytes, Map.class);
            Object rawKeys = jwks.get("keys");
            if (!(rawKeys instanceof List<?> keys)) {
                throw invalidToken();
            }
            if (keys.size() > MAX_JWKS_KEYS) {
                throw invalidToken();
            }
            Map<String, PublicKey> parsedKeys = new ConcurrentHashMap<>();
            for (Object rawKey : keys) {
                if (!(rawKey instanceof Map<?, ?> key)
                        || !"RSA".equals(key.get("kty"))
                        || (key.get("use") != null && !"sig".equals(key.get("use")))
                        || (key.get("alg") != null && !REQUIRED_ALGORITHM.equals(key.get("alg")))) {
                    continue;
                }

                String keyId = stringValue(key.get("kid"));
                String modulus = stringValue(key.get("n"));
                String exponent = stringValue(key.get("e"));
                BigInteger n = new BigInteger(1, Base64.getUrlDecoder().decode(modulus));
                BigInteger e = new BigInteger(1, Base64.getUrlDecoder().decode(exponent));
                PublicKey publicKey = KeyFactory.getInstance("RSA")
                        .generatePublic(new RSAPublicKeySpec(n, e));
                if (!(publicKey instanceof RSAPublicKey rsaKey)
                        || rsaKey.getModulus().bitLength() < MIN_RSA_KEY_BITS) {
                    throw invalidToken();
                }
                parsedKeys.put(keyId, publicKey);
            }
            if (parsedKeys.isEmpty()) {
                throw invalidToken();
            }
            jwksCache.put(providerId, new CachedJwks(Map.copyOf(parsedKeys), clock.instant().plus(JWKS_CACHE_TTL)));
            PublicKey publicKey = parsedKeys.get(kid);
            if (publicKey == null) {
                throw invalidToken();
            }
            return publicKey;
        } catch (HttpTimeoutException exception) {
            log.warn("OIDC JWKS request timed out for configured provider {}", providerId);
            throw invalidToken();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw invalidToken();
        } catch (Exception exception) {
            if (exception instanceof InvalidOidcTokenException invalidToken) {
                throw invalidToken;
            }
            log.warn("OIDC JWKS lookup failed for configured provider {}", providerId);
            throw invalidToken();
        }
    }

    private URI validateJwksUri(String value) {
        try {
            URI uri = URI.create(value);
            boolean https = "https".equalsIgnoreCase(uri.getScheme());
            boolean loopbackHttp = "http".equalsIgnoreCase(uri.getScheme())
                    && uri.getHost() != null
                    && (uri.getHost().equalsIgnoreCase("localhost")
                    || uri.getHost().equals("127.0.0.1")
                    || uri.getHost().equals("::1"));
            if ((!https && !loopbackHttp) || uri.getHost() == null || uri.getUserInfo() != null) {
                throw invalidToken();
            }
            return uri;
        } catch (IllegalArgumentException exception) {
            throw invalidToken();
        }
    }

    private String stringValue(Object value) {
        if (!(value instanceof String string) || string.isBlank()) {
            throw invalidToken();
        }
        return string;
    }

    private boolean beginForcedRefresh(String providerId, Instant now) {
        AtomicBoolean allowed = new AtomicBoolean(false);
        nextForcedRefreshAt.compute(providerId, (ignored, nextAllowedAt) -> {
            if (nextAllowedAt == null || !nextAllowedAt.isAfter(now)) {
                allowed.set(true);
                return now.plus(JWKS_FORCED_REFRESH_COOLDOWN);
            }
            return nextAllowedAt;
        });
        return allowed.get();
    }

    private record CachedJwks(Map<String, PublicKey> keys, Instant expiresAt) {
    }

    private InvalidOidcTokenException invalidToken() {
        return new InvalidOidcTokenException();
    }
}
