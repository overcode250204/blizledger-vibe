package com.overcode250204.common.security;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class InternalGatewayAuthenticationFilterTest {
    private static final String SECRET = "gateway-test-shared-secret-32-bytes-minimum";

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsForgedIdentityHeadersWithoutSignedContext() throws Exception {
        InternalGatewayAuthenticationFilter filter = filter();
        MockHttpServletRequest request = request();
        request.addHeader("X-User-Id", UUID.randomUUID().toString());
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilterInternal(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void failsClosedWhenGatewaySecretIsMissing() throws Exception {
        InternalGatewayAuthenticationFilter filter = filter();
        ReflectionTestUtils.setField(filter, "sharedSecret", "");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request(), response, new MockFilterChain());

        assertEquals(503, response.getStatus());
    }

    @Test
    void allowsPrometheusScrapeOnlyOnItsDedicatedActuatorPath() throws Exception {
        InternalGatewayAuthenticationFilter filter = filter();
        ReflectionTestUtils.setField(filter, "sharedSecret", "");
        MockHttpServletRequest request = request();
        request.setRequestURI("/actuator/prometheus");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilterInternal(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void rejectsContextSignedWithAnotherGatewaySecret() throws Exception {
        InternalGatewayAuthenticationFilter filter = filter();
        GatewayIdentityContext identity = new GatewayIdentityContext(
                UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                "user@example.test", List.of("ADMIN"), List.of("invoice:read"), Instant.now().getEpochSecond());
        MockHttpServletRequest request = request();
        request.addHeader("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(
                identity, "different-gateway-secret-with-32-bytes-min"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void providesVerifiedIdentityToDownstreamRequestAndPrincipal() throws Exception {
        InternalGatewayAuthenticationFilter filter = filter();
        String userId = UUID.randomUUID().toString();
        String tenantId = UUID.randomUUID().toString();
        GatewayIdentityContext identity = new GatewayIdentityContext(userId, tenantId,
                "user@example.test", List.of("ADMIN"), List.of("invoice:read"), Instant.now().getEpochSecond());
        MockHttpServletRequest request = request();
        request.addHeader("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, SECRET));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilterInternal(request, response, chain);

        ServletRequest downstream = chain.getRequest();
        assertNotNull(downstream);
        assertEquals(userId, ((HttpServletRequest) downstream).getHeader("X-User-Id"));
        assertEquals(tenantId, ((HttpServletRequest) downstream).getHeader("X-Tenant-Id"));
        assertEquals("ADMIN", ((HttpServletRequest) downstream).getHeader("X-Roles"));
        assertEquals("user@example.test", ((InternalGatewayAuthenticationFilter.InternalUser)
                SecurityContextHolder.getContext().getAuthentication().getPrincipal()).email());
    }

    @Test
    void revalidatesSignedIdentityDuringAsyncRedispatch() throws Exception {
        InternalGatewayAuthenticationFilter filter = filter();
        String tenantId = UUID.randomUUID().toString();
        GatewayIdentityContext identity = new GatewayIdentityContext(UUID.randomUUID().toString(), tenantId,
                "user@example.test", List.of("AUDITOR"), List.of("audit:read"), Instant.now().getEpochSecond());
        MockHttpServletRequest request = request();
        request.setDispatcherType(DispatcherType.ASYNC);
        request.addHeader("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, SECRET));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
        assertEquals("audit:read", ((InternalGatewayAuthenticationFilter.InternalUser)
                SecurityContextHolder.getContext().getAuthentication().getPrincipal()).permissions());
    }

    @Test
    void rejectsConflictingUnsignedIdentityHeader() throws Exception {
        InternalGatewayAuthenticationFilter filter = filter();
        String tenantId = UUID.randomUUID().toString();
        GatewayIdentityContext identity = new GatewayIdentityContext(UUID.randomUUID().toString(), tenantId,
                "user@example.test", List.of(), List.of(), Instant.now().getEpochSecond());
        MockHttpServletRequest request = request();
        request.addHeader("X-BizLedger-Identity", GatewayIdentityContextSigner.sign(identity, SECRET));
        request.addHeader("X-Tenant-Id", UUID.randomUUID().toString());
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
    }

    private InternalGatewayAuthenticationFilter filter() {
        InternalGatewayAuthenticationFilter filter = new InternalGatewayAuthenticationFilter();
        ReflectionTestUtils.setField(filter, "sharedSecret", SECRET);
        return filter;
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/v1/protected");
        return request;
    }
}
