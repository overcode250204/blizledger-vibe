package com.overcode250204.identityservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.identityservice.config.web.AuthCookieService;
import com.overcode250204.identityservice.dto.auth.AuthResponse;
import com.overcode250204.identityservice.dto.auth.SsoLoginChallengeResponse;
import com.overcode250204.identityservice.dto.auth.SsoAuthorizationCodeLoginRequest;
import com.overcode250204.identityservice.exception.InvalidSsoChallengeException;
import com.overcode250204.identityservice.service.ISsoMfaComplianceService;
import com.overcode250204.identityservice.service.SsoLoginChallengeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SsoMfaComplianceController {
    private final ISsoMfaComplianceService complianceService;
    private final SsoLoginChallengeService challengeService;
    private final AuthCookieService authCookieService;

    @Value("${bizledger.sso.state-cookie-secure:true}")
    private boolean secureStateCookie;

    @GetMapping("/auth/sso/{provider}/authorize")
    @PreAuthorize("permitAll()")
    public ResponseEntity<ApiResponse<SsoLoginChallengeResponse>> authorizeSsoProvider(
            @PathVariable String provider,
            HttpServletResponse response) {
        return issueSsoChallenge(provider, response);
    }

    /** Compatibility endpoint. New clients should use GET /auth/sso/{provider}/authorize. */
    @PostMapping("/auth/sso/challenge")
    @PreAuthorize("permitAll()")
    public ResponseEntity<ApiResponse<SsoLoginChallengeResponse>> createSsoChallenge(
            @RequestParam String provider,
            HttpServletResponse response) {
        return issueSsoChallenge(provider, response);
    }

    private ResponseEntity<ApiResponse<SsoLoginChallengeResponse>> issueSsoChallenge(
            String provider,
            HttpServletResponse response) {
        SsoLoginChallengeResponse challenge = challengeService.issue(provider);
        response.addHeader(HttpHeaders.SET_COOKIE, stateCookie(challenge.state(), Duration.ofMinutes(5)).toString());
        return ResponseEntity.ok(ApiResponse.success(challenge));
    }

    @PostMapping("/auth/sso/{provider}/callback")
    @PreAuthorize("permitAll()")
    public ResponseEntity<ApiResponse<AuthResponse>> ssoCallback(
            @PathVariable String provider,
            @Valid @RequestBody SsoAuthorizationCodeLoginRequest request,
            @CookieValue(name = "BIZLEDGER_SSO_STATE", required = false) String browserState,
            HttpServletResponse response) {
        return completeSsoLogin(provider, request, browserState, response);
    }

    /** Compatibility endpoint. New clients should use POST /auth/sso/{provider}/callback. */
    @PostMapping("/auth/sso/login")
    @PreAuthorize("permitAll()")
    public ResponseEntity<ApiResponse<AuthResponse>> ssoLogin(
            @Valid @RequestBody SsoAuthorizationCodeLoginRequest request,
            @CookieValue(name = "BIZLEDGER_SSO_STATE", required = false) String browserState,
            HttpServletResponse response) {
        return completeSsoLogin(null, request, browserState, response);
    }

    private ResponseEntity<ApiResponse<AuthResponse>> completeSsoLogin(
            String pathProvider,
            SsoAuthorizationCodeLoginRequest request,
            String browserState,
            HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, stateCookie("", Duration.ZERO).toString());
        if ((pathProvider != null && !pathProvider.equals(request.provider()))
                || !constantTimeEquals(browserState, request.state())) {
            throw new InvalidSsoChallengeException();
        }
        AuthResponse auth = complianceService.ssoLoginWithAuthorizationCode(request);
        authCookieService.setRefreshToken(response, auth.refreshToken());
        return ResponseEntity.ok(ApiResponse.success(auth));
    }

    @GetMapping("/auth/sso/providers")
    @PreAuthorize("permitAll()")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listSsoProviders() {
        return ResponseEntity.ok(ApiResponse.success(complianceService.getSsoProviders()));
    }

    private org.springframework.http.ResponseCookie stateCookie(String state, Duration maxAge) {
        return org.springframework.http.ResponseCookie.from("BIZLEDGER_SSO_STATE", state)
                .httpOnly(true)
                .secure(secureStateCookie)
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
    }

    private boolean constantTimeEquals(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return MessageDigest.isEqual(
                left.getBytes(StandardCharsets.UTF_8),
                right.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/mfa/enroll")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> enrollMfa() {
        return ResponseEntity.ok(ApiResponse.success(complianceService.enrollMfa()));
    }

    @PostMapping("/mfa/verify")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> verifyMfa(@RequestBody Map<String, String> body) {
        String code = body.get("code");
        return ResponseEntity.ok(ApiResponse.success(complianceService.verifyMfa(code)));
    }

    @GetMapping("/mfa/status")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> mfaStatus() {
        return ResponseEntity.ok(ApiResponse.success(complianceService.getMfaStatus()));
    }

    @PostMapping("/mfa/disable")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> disableMfa(@RequestBody Map<String, String> body) {
        return ResponseEntity.ok(ApiResponse.success(complianceService.disableMfa(body.get("code"))));
    }

    @GetMapping({"/rate-limit", "/rate-limits/{tenantId}"})
    @PreAuthorize("hasAuthority('compliance:read')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRateLimit(
            @PathVariable(name = "tenantId", required = false) String requestedTenantId) {
        return ResponseEntity.ok(ApiResponse.success(complianceService.getRateLimit(requestedTenantId)));
    }

    @PostMapping("/compliance/data-export")
    @PreAuthorize("hasAuthority('compliance:write')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> requestDataExport(@RequestParam String subjectId) {
        return ResponseEntity.ok(ApiResponse.success(complianceService.requestDataExport(subjectId)));
    }

    @PostMapping({"/compliance/erasure", "/compliance/data-erasure"})
    @PreAuthorize("hasAuthority('compliance:write')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> requestErasure(@RequestParam String subjectId) {
        return ResponseEntity.ok(ApiResponse.success(complianceService.requestErasure(subjectId)));
    }

    @GetMapping("/compliance/data-erasure/{requestId}")
    @PreAuthorize("hasAuthority('compliance:read')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getErasureRequest(@PathVariable String requestId) {
        return ResponseEntity.ok(ApiResponse.success(complianceService.getErasureRequest(requestId)));
    }

    @GetMapping("/compliance/data-erasure")
    @PreAuthorize("hasAuthority('compliance:read')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listErasureRequests() {
        return ResponseEntity.ok(ApiResponse.success(complianceService.listErasureRequests()));
    }

    @PostMapping("/compliance/audit-siem")
    @PreAuthorize("hasAuthority('compliance:write')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> exportAuditSiem(@RequestParam String format) {
        return ResponseEntity.ok(ApiResponse.success(complianceService.exportAuditSiem(format)));
    }

    @GetMapping("/compliance/cdc")
    @PreAuthorize("hasAuthority('compliance:read')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listCdcSubscriptions() {
        return ResponseEntity.ok(ApiResponse.success(complianceService.getCdcSubscriptions()));
    }

    @PostMapping("/compliance/cdc")
    @PreAuthorize("hasAuthority('compliance:write')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> createCdcSubscription(
            @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(ApiResponse.success(complianceService.createCdcSubscription(body)));
    }


}
