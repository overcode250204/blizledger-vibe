package com.overcode250204.identityservice.filter;

import com.overcode250204.identityservice.exception.AuthSessionRevocationUnavailableException;
import com.overcode250204.identityservice.service.AuthSessionRevocationStore;
import com.overcode250204.identityservice.service.impl.JwtTokenService;
import com.overcode250204.identityservice.testutil.JwtTestKeys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import jakarta.servlet.FilterChain;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JwtAuthenticationFilterTest {
    private JwtAuthenticationFilter filter;
    private AuthSessionRevocationStore revocationStore;
    private JwtTokenService jwtTokenService;

    @BeforeEach
    void setUp() {
        revocationStore = mock(AuthSessionRevocationStore.class);
        jwtTokenService = new JwtTokenService(JwtTestKeys.properties("bizledger", 60, 7));
        filter = new JwtAuthenticationFilter(jwtTokenService, revocationStore);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsRevokedSessionBeforeProtectedIdentityController() throws Exception {
        UUID sessionId = UUID.randomUUID();
        when(revocationStore.isRevoked(sessionId)).thenReturn(true);
        MockHttpServletRequest request = request(sessionId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        verifyNoInteractions(chain);
        verify(revocationStore).isRevoked(sessionId);
    }

    @Test
    void failsClosedWith503WhenRevocationStoreIsUnavailable() throws Exception {
        UUID sessionId = UUID.randomUUID();
        when(revocationStore.isRevoked(sessionId))
                .thenThrow(new AuthSessionRevocationUnavailableException(
                        new org.springframework.dao.DataAccessResourceFailureException("redis unavailable")));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(sessionId), response, mock(FilterChain.class));

        assertEquals(503, response.getStatus());
    }

    @Test
    void allowsActiveSessionAndSetsAuthenticatedPrincipal() throws Exception {
        UUID sessionId = UUID.randomUUID();
        when(revocationStore.isRevoked(sessionId)).thenReturn(false);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(sessionId), response, chain);

        assertEquals(200, response.getStatus());
        assertTrue(SecurityContextHolder.getContext().getAuthentication().isAuthenticated());
        verify(chain).doFilter(any(), any());
    }

    private MockHttpServletRequest request(UUID sessionId) {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        String token = jwtTokenService.generateAccessToken(userId, tenantId, "user@example.test",
                List.of("OWNER"), List.of("user:read"), sessionId);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/users");
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }
}
