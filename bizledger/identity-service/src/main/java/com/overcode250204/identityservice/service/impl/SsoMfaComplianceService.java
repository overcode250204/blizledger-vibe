package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.outbox.OutboxEvent;
import com.overcode250204.identityservice.dto.auth.AuthResponse;
import com.overcode250204.identityservice.dto.auth.SsoAuthorizationCodeLoginRequest;
import com.overcode250204.identityservice.entity.*;
import com.overcode250204.identityservice.exception.UserInactiveException;
import com.overcode250204.identityservice.outbox.OutboxEventRepository;
import com.overcode250204.identityservice.outbox.OutboxHelper;
import com.overcode250204.identityservice.repository.*;
import com.overcode250204.identityservice.service.ISsoMfaComplianceService;
import com.overcode250204.identityservice.service.OidcAuthorizationCodeClient;
import com.overcode250204.identityservice.service.SsoLoginChallengeService;
import com.overcode250204.identityservice.util.OidcTokenValidator;
import com.overcode250204.identityservice.util.TotpUtil;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.net.URLEncoder;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SsoMfaComplianceService implements ISsoMfaComplianceService {

    private static final ObjectMapper ERASURE_JSON_MAPPER = new ObjectMapper();
    private static final List<String> ERASURE_PROCESSED_SERVICES = List.of("identity");
    private static final List<String> ERASURE_PENDING_SERVICES = List.of(
            "catalog", "inventory", "orders", "payments", "reporting", "audit", "notifications");
    private static final List<String> ERASURE_ANONYMIZED_FIELDS = List.of(
            "fullName", "email", "passwordHash", "mfaSecret", "mfaEnabled", "mfaLastUsedCounter",
            "ssoSubject", "ssoProvider", "active");
    private static final List<String> ERASURE_RETAINED_FIELDS = List.of("id", "tenantId", "createdAt");

    private static final List<String> DEFAULT_OWNER_PERMISSIONS = List.of(
            "product.manage",
            "inventory.manage",
            "order.create",
            "order.approve",
            "payment.manage",
            "report.view",
            "user.manage");

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRoleRepository userRoleRepository;
    private final AuthSessionService authSessionService;
    private final CdcSubscriptionRepository cdcSubscriptionRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final DataErasureRequestRepository dataErasureRequestRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final OutboxHelper outboxHelper;
    private final SsoLoginChallengeService ssoLoginChallengeService;
    private final OidcTokenValidator oidcTokenValidator;
    private final OidcAuthorizationCodeClient authorizationCodeClient;
    private final MfaSecretCrypto mfaSecretCrypto;

    @Override
    @Transactional
    public AuthResponse ssoLoginWithAuthorizationCode(SsoAuthorizationCodeLoginRequest request) {
        ssoLoginChallengeService.consume(request.provider(), request.state(), request.nonce());
        String idToken = authorizationCodeClient.exchange(request.provider(), request.code(), request.codeVerifier());
        return authenticateWithIdToken(request.provider(), idToken, request.nonce());
    }

    private AuthResponse authenticateWithIdToken(String provider, String idToken, String nonce) {
        Map<String, Object> claims = oidcTokenValidator.parseAndValidateToken(provider, idToken, nonce);

        String email = (String) claims.get("email");
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("OIDC ID Token has missing or empty email field");
        }
        email = email.trim().toLowerCase();
        String sub = (String) claims.get("sub");

        String fullName = (String) claims.get("name");
        if (fullName == null || fullName.isBlank()) {
            fullName = (String) claims.get("given_name");
        }
        if (fullName == null || fullName.isBlank()) {
            fullName = email.split("@")[0];
        }

        Optional<User> userOpt = userRepository.findByEmail(email);
        User user;

        if (userOpt.isPresent()) {
            user = userOpt.get();
            if (!user.isActive()) {
                throw new UserInactiveException(email);
            }
            if (user.getSsoProvider() != null || user.getSsoSubject() != null) {
                if (!provider.equals(user.getSsoProvider())
                        || !sub.equals(user.getSsoSubject())) {
                    throw new BadCredentialsException("The account is linked to a different federated identity");
                }
            } else {
                user.setSsoProvider(provider);
                user.setSsoSubject(sub);
                userRepository.save(user);
            }
        } else {
            // User does not exist, auto-onboard a new tenant and user mapping
            UUID tenantId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            String tenantName = fullName + "'s Business";
            String rawCode = email.split("@")[0].replaceAll("[^a-zA-Z0-9 ]", "").trim().replace(" ", "_");
            String tenantCode = rawCode.toUpperCase() + "_TENANT";

            // If tenant code exists, append random suffix
            if (tenantRepository.existsByCode(tenantCode)) {
                tenantCode = tenantCode + "_"
                        + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
            }

            Tenant tenant = new Tenant(
                    tenantId,
                    tenantName,
                    tenantCode,
                    "ACTIVE",
                    OffsetDateTime.now());
            tenantRepository.save(tenant);

            user = User.builder()
                    .id(userId)
                    .tenantId(tenantId)
                    .email(email)
                    .passwordHash(UUID.randomUUID().toString()) // Random hash since they use SSO
                    .fullName(fullName)
                    .active(true)
                    .createdAt(OffsetDateTime.now())
                    .ssoProvider(provider)
                    .ssoSubject(sub)
                    .mfaEnabled(false)
                    .build();
            userRepository.save(user);

            Role ownerRole = new Role(UUID.randomUUID(), tenantId, "OWNER", "Owner");
            roleRepository.save(ownerRole);

            // Assign default permissions
            for (String permissionCode : DEFAULT_OWNER_PERMISSIONS) {
                Permission permission = permissionRepository.findByCode(permissionCode)
                        .orElseGet(() -> permissionRepository.save(
                                new Permission(UUID.randomUUID(), permissionCode,
                                        permissionCode)));
                userRoleRepository.assignPermissionToRole(ownerRole.getId(), permission.getId());
            }

            userRoleRepository.assignRoleToUser(user.getId(), ownerRole.getId());
        }

        List<String> roles = userRoleRepository.findRoleCodesByUserId(user.getId());
        List<String> permissions = userRoleRepository.findPermissionCodesByUserId(user.getId());

        return authSessionService.createSessionResponse(user, roles, permissions, true);
    }

    @Override
    public List<Map<String, Object>> getSsoProviders() {
        return List.of(
                Map.of("id", "sso-okta", "name", "Okta", "protocol", "OIDC",
                        "status", oidcTokenValidator.isProviderEnabled("sso-okta") ? "configured" : "not_configured"),
                Map.of("id", "sso-azure", "name", "Azure AD", "protocol", "SAML", "status",
                        "not_configured"),
                Map.of("id", "sso-google", "name", "Google Workspace", "protocol", "OIDC", "status",
                        oidcTokenValidator.isProviderEnabled("sso-google") ? "configured" : "not_configured"));
    }

    @Override
    @Transactional
    public Map<String, Object> enrollMfa() {
        AuthenticatedUser principal = currentAuthenticatedUser();
        User user = userRepository.findByIdAndTenantIdForUpdate(principal.userId(), principal.tenantId())
                .filter(User::isActive)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Authenticated user is unavailable"));
        if (user.isMfaEnabled()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "MFA is already enabled");
        }

        String secret = TotpUtil.generateSecretKey();
        user.setMfaSecret(mfaSecretCrypto.encrypt(secret));
        user.setMfaLastUsedCounter(null);
        user.setMfaFailedAttempts(0);
        user.setMfaLockedUntil(null);
        userRepository.save(user);

        String qrUri = "otpauth://totp/BizLedger:" + URLEncoder.encode(user.getEmail(), StandardCharsets.UTF_8)
                + "?secret=" + secret
                + "&issuer=BizLedger";

        return Map.of(
                "secret", secret,
                "qrUri", qrUri);
    }

    @Override
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public Map<String, Object> verifyMfa(String code) {
        AuthenticatedUser principal = currentAuthenticatedUser();
        User user = userRepository.findByIdAndTenantIdForUpdate(principal.userId(), principal.tenantId())
                .filter(User::isActive)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Authenticated user is unavailable"));

        if (user.getMfaSecret() == null) {
            throw new BadCredentialsException(
                    "MFA enrollment has not been initialized. Please enroll first.");
        }
        if (user.isMfaEnabled()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "MFA is already enabled");
        }
        OffsetDateTime now = OffsetDateTime.now();
        ensureMfaNotLocked(user, now);
        String secret = mfaSecretCrypto.decrypt(user.getMfaSecret());
        if (!mfaSecretCrypto.isEncrypted(user.getMfaSecret())) {
            user.setMfaSecret(mfaSecretCrypto.encrypt(secret));
        }
        Long matchedCounter = TotpUtil.matchingCounter(secret, code, System.currentTimeMillis());
        if (matchedCounter == null || (user.getMfaLastUsedCounter() != null
                && matchedCounter <= user.getMfaLastUsedCounter())) {
            recordMfaFailure(user, now);
            userRepository.save(user);
            throw new BadCredentialsException("Invalid MFA code");
        }

        user.setMfaEnabled(true);
        user.setMfaLastUsedCounter(matchedCounter);
        user.setMfaFailedAttempts(0);
        user.setMfaLockedUntil(null);
        userRepository.save(user);
        authSessionService.revokeAllForUser(user.getId());
        return Map.of("verified", true, "enabled", true, "reauthenticate", true);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getMfaStatus() {
        AuthenticatedUser principal = currentAuthenticatedUser();
        User user = userRepository.findByIdAndTenantId(principal.userId(), principal.tenantId())
                .filter(User::isActive)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Authenticated user is unavailable"));
        return Map.of("enabled", user.isMfaEnabled());
    }

    @Override
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public Map<String, Object> disableMfa(String code) {
        AuthenticatedUser principal = currentAuthenticatedUser();
        User user = userRepository.findByIdAndTenantIdForUpdate(principal.userId(), principal.tenantId())
                .filter(User::isActive)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Authenticated user is unavailable"));
        if (!user.isMfaEnabled() || user.getMfaSecret() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "MFA is not enabled");
        }
        OffsetDateTime now = OffsetDateTime.now();
        ensureMfaNotLocked(user, now);
        String secret = mfaSecretCrypto.decrypt(user.getMfaSecret());
        Long matchedCounter = TotpUtil.matchingCounter(secret, code, System.currentTimeMillis());
        if (matchedCounter == null || (user.getMfaLastUsedCounter() != null
                && matchedCounter <= user.getMfaLastUsedCounter())) {
            recordMfaFailure(user, now);
            userRepository.save(user);
            throw new BadCredentialsException("Invalid MFA code");
        }
        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        user.setMfaLastUsedCounter(null);
        user.setMfaFailedAttempts(0);
        user.setMfaLockedUntil(null);
        userRepository.save(user);
        authSessionService.revokeAllForUser(user.getId());
        return Map.of("enabled", false, "reauthenticate", true);
    }

    private AuthenticatedUser currentAuthenticatedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser principal)) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated user context is required");
        }
        return principal;
    }

    private void ensureMfaNotLocked(User user, OffsetDateTime now) {
        if (user.getMfaLockedUntil() != null && user.getMfaLockedUntil().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "MFA verification is temporarily locked");
        }
        if (user.getMfaLockedUntil() != null && !user.getMfaLockedUntil().isAfter(now)) {
            user.setMfaLockedUntil(null);
            user.setMfaFailedAttempts(0);
        }
    }

    private void recordMfaFailure(User user, OffsetDateTime now) {
        user.setMfaFailedAttempts(user.getMfaFailedAttempts() + 1);
        if (user.getMfaFailedAttempts() >= 5) {
            user.setMfaLockedUntil(now.plusMinutes(15));
        }
    }

    @Override
    public Map<String, Object> getRateLimit(String tenantId) {
        AuthenticatedUser actor = requireComplianceActor("compliance:read");
        String authorizedTenantId = actor.tenantId().toString();
        if (tenantId != null && !authorizedTenantId.equals(tenantId)) {
            throw new AccessDeniedException("Not authorized for requested tenant");
        }
        Map<String, Object> policy = new LinkedHashMap<>();
        policy.put("tenantId", authorizedTenantId);
        policy.put("limit", 10000);
        policy.put("remaining", null);
        policy.put("resetAt", null);
        policy.put("refillPerSecond", 2.77);
        policy.put("enforcement", "gateway-redis-token-bucket");
        return policy;
    }

    @Override
    public Map<String, Object> requestDataExport(String subjectId) {
        AuthenticatedUser actor = requireComplianceActor("compliance:write");
        User usr = findSubjectInTenant(subjectId, actor.tenantId());

        List<String> roles = userRoleRepository.findRoleCodesByUserId(usr.getId());
        List<String> permissions = userRoleRepository.findPermissionCodesByUserId(usr.getId());
        Tenant tenant = tenantRepository.findById(usr.getTenantId()).orElse(null);

        Map<String, Object> profile = new HashMap<>();
        profile.put("user_id", usr.getId().toString());
        profile.put("email", usr.getEmail());
        profile.put("full_name", usr.getFullName());
        profile.put("sso_provider", usr.getSsoProvider());
        profile.put("sso_subject", usr.getSsoSubject());
        profile.put("mfa_enabled", usr.isMfaEnabled());
        profile.put("created_at", usr.getCreatedAt() != null ? usr.getCreatedAt().toString() : "");
        profile.put("roles", roles);
        profile.put("permissions", permissions);
        if (tenant != null) {
            profile.put("tenant", Map.of(
                    "id", tenant.getId().toString(),
                    "name", tenant.getName(),
                    "code", tenant.getCode(),
                    "status", tenant.getStatus()));
        }

        try {
            ObjectMapper mapper = new ObjectMapper();
            mapper.registerModule(new JavaTimeModule());
            String json = mapper.writeValueAsString(profile);
            String base64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            String dataUri = "data:application/json;base64," + base64;

            return Map.of(
                    "status", "PARTIAL",
                    "includedServices", List.of("identity"),
                    "missingServices", List.of("catalog", "inventory", "orders", "payments", "audit", "notifications"),
                    "downloadUrl", dataUri,
                    "exportedData", profile);
        } catch (Exception e) {
            throw new RuntimeException("Error executing data export JSON serialization: " + e.getMessage(),
                    e);
        }
    }

    @Override
    @Transactional
    public Map<String, Object> requestErasure(String subjectId) {
        AuthenticatedUser actor = requireComplianceActor("compliance:write");
        User usr = findSubjectInTenant(subjectId, actor.tenantId());
        OffsetDateTime now = OffsetDateTime.now();
        UUID requestId = UUID.randomUUID();

        usr.setFullName("GDPR-ANONYMIZED");
        usr.setEmail("anonymized-" + usr.getId().toString() + "@bizledger.io");
        usr.setPasswordHash("DELETED");
        usr.setMfaSecret(null);
        usr.setMfaEnabled(false);
        usr.setMfaLastUsedCounter(null);
        usr.setSsoSubject(null);
        usr.setSsoProvider(null);
        usr.setActive(false);
        userRepository.save(usr);
        authSessionService.revokeAllForUser(usr.getId());
        int revokedApiKeys = apiKeyRepository.revokeActiveForUser(actor.tenantId(), usr.getId(), now);

        DataErasureRequest request = new DataErasureRequest();
        request.setId(requestId);
        request.setTenantId(actor.tenantId());
        request.setSubjectId(usr.getId());
        request.setRequestedBy(actor.userId());
        request.setStatus("PARTIAL");
        request.setProcessedServices("[\"identity\"]");
        request.setPendingServices("[\"catalog\",\"inventory\",\"orders\",\"payments\",\"reporting\",\"audit\",\"notifications\"]");
        request.setAnonymizedFields("[\"fullName\",\"email\",\"passwordHash\",\"mfaSecret\",\"mfaEnabled\",\"mfaLastUsedCounter\",\"ssoSubject\",\"ssoProvider\",\"active\"]");
        request.setRetainedFields("[\"id\",\"tenantId\",\"createdAt\"]");
        request.setApiKeysRevoked(revokedApiKeys);
        request.setReason("Identity profile and credentials were redacted. Downstream services remain pending; retained financial records require an approved tenant retention policy.");
        request.setRequestedAt(now);
        request.setIdentityProcessedAt(now);
        dataErasureRequestRepository.save(request);

        outboxHelper.saveEvent(
                "compliance.events",
                "compliance.data-erasure.requested",
                "identity-service",
                actor.tenantId(),
                Map.of(
                        "requestId", requestId.toString(),
                        "subjectId", usr.getId().toString(),
                        "requestedBy", actor.userId().toString(),
                        "requestedAt", now.toString(),
                        "pendingServices", ERASURE_PENDING_SERVICES,
                        "retentionDecision", "REQUIRES_TENANT_POLICY"));

        return erasureRequestResponse(request);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getErasureRequest(String requestId) {
        AuthenticatedUser actor = requireComplianceActor("compliance:read");
        UUID id;
        try {
            id = UUID.fromString(requestId);
        } catch (RuntimeException invalidId) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Data erasure request not found");
        }
        DataErasureRequest request = dataErasureRequestRepository.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Data erasure request not found"));
        return erasureRequestResponse(request);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listErasureRequests() {
        AuthenticatedUser actor = requireComplianceActor("compliance:read");
        return dataErasureRequestRepository.findTop50ByTenantIdOrderByRequestedAtDesc(actor.tenantId())
                .stream()
                .map(this::erasureRequestResponse)
                .toList();
    }

    private Map<String, Object> erasureRequestResponse(DataErasureRequest request) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("requestId", request.getId().toString());
        response.put("tenantId", request.getTenantId().toString());
        response.put("subjectId", request.getSubjectId().toString());
        response.put("status", request.getStatus());
        response.put("processedServices", decodeStringList(request.getProcessedServices()));
        response.put("pendingServices", decodeStringList(request.getPendingServices()));
        response.put("anonymizedFields", decodeStringList(request.getAnonymizedFields()));
        response.put("retainedFields", decodeStringList(request.getRetainedFields()));
        response.put("revokedApiKeys", request.getApiKeysRevoked());
        response.put("reason", request.getReason());
        response.put("requestedAt", request.getRequestedAt().toString());
        response.put("identityProcessedAt", request.getIdentityProcessedAt().toString());
        return response;
    }

    private List<String> decodeStringList(String json) {
        try {
            return ERASURE_JSON_MAPPER.readValue(json, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException invalidStoredValue) {
            throw new IllegalStateException("Stored erasure request contains an invalid service/field list", invalidStoredValue);
        }
    }

    @Override
    public Map<String, Object> exportAuditSiem(String format) {
        AuthenticatedUser actor = requireComplianceActor("compliance:write");
        if (!"ndjson".equalsIgnoreCase(format)) {
            throw new IllegalArgumentException("format must be ndjson");
        }
        final int batchSize = 500;
        final int maxRecords = 10_000;
        long total = outboxEventRepository.countTenantEvents(actor.tenantId().toString());
        StringBuilder ndjsonBuilder = new StringBuilder();
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        int records = (int) Math.min(total, maxRecords);
        for (int offset = 0; offset < records; offset += batchSize) {
            List<OutboxEvent> events = outboxEventRepository.findTenantEvents(
                    actor.tenantId().toString(), Math.min(batchSize, records - offset), offset);
            for (OutboxEvent event : events) {
                try {
                    Map<String, Object> map = new HashMap<>();
                    map.put("eventId", event.getEventId());
                    map.put("eventType", event.getEventType());
                    map.put("topic", event.getTopic());
                    map.put("status", event.getStatus());
                    map.put("retryCount", event.getRetryCount());
                    map.put("createdAt",
                            event.getCreatedAt() != null ? event.getCreatedAt().toString() : "");
                    map.put("publishedAt",
                            event.getPublishedAt() != null ? event.getPublishedAt().toString() : "");
                    map.put("payload", mapper.readValue(event.getPayload(), Map.class));
                    ndjsonBuilder.append(mapper.writeValueAsString(map)).append("\n");
                } catch (Exception e) {
                    throw new IllegalStateException("Unable to serialize tenant audit event", e);
                }
            }
        }

        String content = ndjsonBuilder.toString();
        String base64 = Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8));
        String mimeType = "application/x-ndjson";
        String dataUri = "data:" + mimeType + ";base64," + base64;

        return Map.of(
                "url", dataUri,
                "records", records,
                "truncated", total > records,
                "format", format.toLowerCase(Locale.ROOT));
    }

    @Override
    public List<Map<String, Object>> getCdcSubscriptions() {
        AuthenticatedUser actor = requireComplianceActor("compliance:read");
        List<CdcSubscription> subs = cdcSubscriptionRepository.findByTenantIdOrderByLastSyncAtDesc(actor.tenantId());
        List<Map<String, Object>> list = new ArrayList<>();
        for (CdcSubscription sub : subs) {
            list.add(Map.of(
                    "id", sub.getId().toString(),
                    "endpoint", sub.getEndpoint(),
                    "tables", sub.getTablesList(),
                    "lastSyncAt", sub.getLastSyncAt() != null ? sub.getLastSyncAt().toString() : "",
                    "status", sub.getStatus()));
        }
        return list;
    }

    @Override
    @Transactional
    public Map<String, Object> createCdcSubscription(Map<String, Object> body) {
        AuthenticatedUser actor = requireComplianceActor("compliance:write");
        if (body == null || !(body.get("endpoint") instanceof String endpoint)
                || !(body.get("tables") instanceof List<?> rawTables)) {
            throw new IllegalArgumentException("endpoint and at least one table are required");
        }
        List<String> tables = rawTables.stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .map(String::trim)
                .filter(table -> !table.isEmpty())
                .distinct()
                .toList();
        if (endpoint.isBlank() || tables.isEmpty() || tables.size() != rawTables.size()) {
            throw new IllegalArgumentException("endpoint and at least one valid table are required");
        }

        CdcSubscription sub = new CdcSubscription();
        sub.setId(UUID.randomUUID());
        sub.setTenantId(actor.tenantId());
        sub.setEndpoint(endpoint);
        sub.setTablesList(tables);
        sub.setStatus("active");
        sub.setLastSyncAt(OffsetDateTime.now());

        CdcSubscription saved = cdcSubscriptionRepository.save(sub);

        return Map.of(
                "id", saved.getId().toString(),
                "endpoint", saved.getEndpoint(),
                "tables", saved.getTablesList(),
                "lastSyncAt", saved.getLastSyncAt().toString(),
                "status", saved.getStatus());
    }

    private AuthenticatedUser requireComplianceActor(String permission) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser actor)) {
            throw new AuthenticationCredentialsNotFoundException("Authenticated user context is required");
        }
        if (actor.tenantId() == null || actor.userId() == null
                || actor.permissions() == null || !actor.permissions().contains(permission)) {
            throw new AccessDeniedException("Not authorized for tenant compliance operation");
        }
        return actor;
    }

    private User findSubjectInTenant(String subjectId, UUID tenantId) {
        if (subjectId == null || subjectId.isBlank()) {
            throw new IllegalArgumentException("subjectId is required");
        }
        try {
            return userRepository.findByIdAndTenantId(UUID.fromString(subjectId), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Data subject not found"));
        } catch (IllegalArgumentException invalidUuid) {
            return userRepository.findByEmailAndTenantId(subjectId.trim().toLowerCase(Locale.ROOT), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Data subject not found"));
        }
    }
}
