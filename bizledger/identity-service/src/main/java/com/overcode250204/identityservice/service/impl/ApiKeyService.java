package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.dto.apikey.ApiKeyAuthenticationResponse;
import com.overcode250204.identityservice.dto.apikey.ApiKeyDto;
import com.overcode250204.identityservice.dto.apikey.CreateApiKeyRequest;
import com.overcode250204.identityservice.dto.apikey.CreateApiKeyResponse;
import com.overcode250204.identityservice.entity.ApiKey;
import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.exception.InvalidApiKeyException;
import com.overcode250204.identityservice.repository.ApiKeyRepository;
import com.overcode250204.identityservice.repository.UserRepository;
import com.overcode250204.identityservice.repository.UserRoleRepository;
import com.overcode250204.identityservice.service.IApiKeyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiKeyService implements IApiKeyService {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String KEY_PREFIX = "blk_live_";
    private static final int KEY_BYTES = 32;

    private final ApiKeyRepository apiKeyRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;

    @Value("${bizledger.api-keys.pepper:}")
    private String pepper;

    @Value("${bizledger.api-keys.default-expiration-days:90}")
    private int defaultExpirationDays;

    @Override
    @Transactional(readOnly = true)
    public List<ApiKeyDto> listApiKeys() {
        AuthenticatedUser actor = requireActor("apikey:read");
        OffsetDateTime now = OffsetDateTime.now();
        return apiKeyRepository.findByTenantIdOrderByCreatedAtDesc(actor.tenantId()).stream()
                .map(key -> new ApiKeyDto(
                        key.getId(),
                        key.getName(),
                        key.getKeyPrefix(),
                        splitScopes(key.getScopes()),
                        key.getRevokedAt() != null ? "revoked"
                                : key.getExpiresAt() != null && !key.getExpiresAt().isAfter(now) ? "expired" : "active",
                        key.getLastUsedAt(),
                        key.getCreatedAt(),
                        key.getExpiresAt()))
                .toList();
    }

    @Override
    @Transactional
    public CreateApiKeyResponse createApiKey(CreateApiKeyRequest request) {
        AuthenticatedUser actor = requireActor("apikey:write");
        if (request == null || request.name() == null || request.name().isBlank()
                || request.scopes() == null || request.scopes().isEmpty()) {
            throw new IllegalArgumentException("A key name and at least one permission scope are required");
        }

        User owner = userRepository.findByIdAndTenantId(actor.userId(), actor.tenantId())
                .filter(User::isActive)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Active API key owner not found"));
        Set<String> currentPermissions = Set.copyOf(userRoleRepository.findPermissionCodesByUserId(owner.getId()));
        Set<String> grantedBySession = Set.copyOf(actor.permissions());
        LinkedHashSet<String> requestedScopes = new LinkedHashSet<>();
        for (String scope : request.scopes()) {
            if (scope == null || scope.isBlank() || scope.contains("*")
                    || !currentPermissions.contains(scope) || !grantedBySession.contains(scope)) {
                throw new AccessDeniedException("API key scopes must be permissions held by the issuing user");
            }
            requestedScopes.add(scope.trim());
        }
        if (requestedScopes.isEmpty()) {
            throw new IllegalArgumentException("At least one valid API key permission is required");
        }

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = request.expiresAt() == null
                ? now.plusDays(Math.max(1, defaultExpirationDays))
                : request.expiresAt();
        if (!expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("API key expiration must be in the future");
        }

        byte[] random = new byte[KEY_BYTES];
        SECURE_RANDOM.nextBytes(random);
        String rawKey = KEY_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        String keyPrefix = rawKey.substring(0, Math.min(16, rawKey.length()));
        ApiKey key = ApiKey.builder()
                .id(UUID.randomUUID())
                .tenantId(owner.getTenantId())
                .userId(owner.getId())
                .name(request.name().trim())
                .keyHash(hashKey(rawKey))
                .keyPrefix(keyPrefix)
                .scopes(String.join(",", requestedScopes))
                .createdAt(now)
                .expiresAt(expiresAt)
                .build();
        apiKeyRepository.save(key);

        log.info("Created API key metadata id={} tenantId={} ownerId={}", key.getId(), key.getTenantId(), key.getUserId());
        return new CreateApiKeyResponse(key.getId(), key.getName(), keyPrefix,
                List.copyOf(requestedScopes), "active", null, now, expiresAt, rawKey);
    }

    @Override
    @Transactional
    public void revokeApiKey(UUID id) {
        AuthenticatedUser actor = requireActor("apikey:write");
        ApiKey key = apiKeyRepository.findByTenantIdAndId(actor.tenantId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "API key not found"));
        if (key.getRevokedAt() == null) {
            key.setRevokedAt(OffsetDateTime.now());
            apiKeyRepository.save(key);
        }
    }

    @Override
    @Transactional
    public ApiKeyAuthenticationResponse validateApiKey(String rawApiKey) {
        if (rawApiKey == null || rawApiKey.length() > 128 || !rawApiKey.startsWith(KEY_PREFIX)) {
            throw new InvalidApiKeyException();
        }
        String presentedHash = hashKey(rawApiKey);
        ApiKey key = apiKeyRepository.findByKeyHash(presentedHash).orElseThrow(InvalidApiKeyException::new);
        OffsetDateTime now = OffsetDateTime.now();
        if (key.getRevokedAt() != null || key.getExpiresAt() == null || !key.getExpiresAt().isAfter(now)) {
            throw new InvalidApiKeyException();
        }
        User owner = userRepository.findByIdAndTenantId(key.getUserId(), key.getTenantId())
                .filter(User::isActive)
                .orElseThrow(InvalidApiKeyException::new);
        Set<String> currentPermissions = Set.copyOf(userRoleRepository.findPermissionCodesByUserId(owner.getId()));
        List<String> effectivePermissions = splitScopes(key.getScopes()).stream()
                .filter(currentPermissions::contains)
                .toList();
        if (effectivePermissions.isEmpty()) {
            throw new InvalidApiKeyException();
        }
        key.setLastUsedAt(now);
        apiKeyRepository.save(key);
        return new ApiKeyAuthenticationResponse(owner.getId(), owner.getTenantId(), owner.getEmail(),
                effectivePermissions);
    }

    private AuthenticatedUser requireActor(String permission) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser actor)) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated user context is required");
        }
        if (actor.userId() == null || actor.tenantId() == null
                || actor.permissions() == null || !actor.permissions().contains(permission)) {
            throw new AccessDeniedException("Not authorized to manage API keys");
        }
        return actor;
    }

    private List<String> splitScopes(String scopes) {
        if (scopes == null || scopes.isBlank()) return List.of();
        return List.of(scopes.split(","));
    }

    private String hashKey(String rawKey) {
        byte[] pepperBytes = pepper == null ? new byte[0] : pepper.getBytes(StandardCharsets.UTF_8);
        if (pepperBytes.length < 32) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "API key authentication is not configured");
        }
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(pepperBytes, "HmacSHA256"));
            return HexFormat.of().formatHex(hmac.doFinal(rawKey.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception unavailable) {
            throw new IllegalStateException("API key hashing is unavailable", unavailable);
        }
    }
}
