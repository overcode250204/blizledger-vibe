package com.overcode250204.identityservice.controller;

import com.overcode250204.identityservice.dto.auth.SsoAuthorizationCodeLoginRequest;
import com.overcode250204.identityservice.dto.auth.AuthResponse;
import com.overcode250204.identityservice.config.web.AuthCookieService;
import com.overcode250204.identityservice.exception.InvalidSsoChallengeException;
import com.overcode250204.identityservice.service.ISsoMfaComplianceService;
import com.overcode250204.identityservice.service.SsoLoginChallengeService;
import com.overcode250204.identityservice.testutil.JwtTestKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SsoMfaComplianceControllerTest {
    private final ISsoMfaComplianceService complianceService = mock(ISsoMfaComplianceService.class);
    private final SsoLoginChallengeService challengeService = mock(SsoLoginChallengeService.class);
    private final AuthCookieService authCookieService = new AuthCookieService(
            JwtTestKeys.properties("bizledger", 60, 7));
    private SsoMfaComplianceController controller;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        controller = new SsoMfaComplianceController(complianceService, challengeService, authCookieService);
        ReflectionTestUtils.setField(controller, "secureStateCookie", true);
        ReflectionTestUtils.setField(authCookieService, "secure", false);
        ReflectionTestUtils.setField(authCookieService, "path", "/identity-service/api/v1/auth");
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void rejectsCodeLoginWithoutMatchingHttpOnlyStateCookie() {
        var request = new SsoAuthorizationCodeLoginRequest(
                "sso-test", "code", "state-1", "nonce-1", "v".repeat(43));

        assertThrows(InvalidSsoChallengeException.class,
                () -> controller.ssoLogin(request, "state-2", new MockHttpServletResponse()));

        verifyNoInteractions(complianceService);
    }

    @Test
    void sendsCodeLoginToServiceAndClearsStateCookie() {
        var request = new SsoAuthorizationCodeLoginRequest(
                "sso-test", "code", "state-1", "nonce-1", "v".repeat(43));
        when(complianceService.ssoLoginWithAuthorizationCode(request)).thenReturn(new AuthResponse(
                "access", "Bearer", java.util.UUID.randomUUID(), java.util.UUID.randomUUID(),
                "owner@example.test", "Owner", java.util.List.of("OWNER"), java.util.List.of(), "refresh"));
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();

        var response = controller.ssoLogin(request, "state-1", servletResponse);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(true, servletResponse.getHeader("Set-Cookie").contains("HttpOnly"));
        assertEquals(true, servletResponse.getHeader("Set-Cookie").contains("Max-Age=0"));
        verify(complianceService).ssoLoginWithAuthorizationCode(request);
    }

    @Test
    void exposesCanonicalDataErasureRouteAndKeepsLegacyAlias() throws Exception {
        when(complianceService.requestErasure("subject-1"))
                .thenReturn(java.util.Map.of("anonymized", 1, "retained", 0, "reason", "requested"));

        mvc.perform(post("/api/v1/compliance/data-erasure").param("subjectId", "subject-1"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/compliance/erasure").param("subjectId", "subject-1"))
                .andExpect(status().isOk());

        verify(complianceService, org.mockito.Mockito.times(2)).requestErasure("subject-1");
    }

    @Test
    void exposesTenantScopedRateLimitRouteAndRetainsLegacyAlias() throws Exception {
        String tenantId = java.util.UUID.randomUUID().toString();
        String otherTenantId = java.util.UUID.randomUUID().toString();
        when(complianceService.getRateLimit(tenantId)).thenReturn(java.util.Map.of(
                "tenantId", tenantId, "limit", 10000, "remaining", 9000, "resetAt", "2030-01-01T00:00:00Z"));

        mvc.perform(get("/api/v1/rate-limits/{tenantId}", tenantId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(tenantId));
        mvc.perform(get("/api/v1/rate-limit").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/rate-limits/{tenantId}", otherTenantId).header("X-Tenant-Id", tenantId))
                .andExpect(status().isForbidden());

        verify(complianceService, org.mockito.Mockito.times(2)).getRateLimit(tenantId);
    }
}
