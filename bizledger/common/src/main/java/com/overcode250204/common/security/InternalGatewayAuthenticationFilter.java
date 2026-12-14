package com.overcode250204.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
public class InternalGatewayAuthenticationFilter extends OncePerRequestFilter {
    @Value("${bizledger.gateway.shared-secret:}")
    private String sharedSecret;

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (isPublicPath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (sharedSecret == null || sharedSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Gateway trust is not configured");
            return;
        }

        GatewayIdentityContext identity;
        try {
            if (Collections.list(request.getHeaders("X-BizLedger-Identity")).size() != 1) {
                throw new IllegalArgumentException("Exactly one signed identity context is required");
            }
            identity = GatewayIdentityContextSigner.verify(
                    request.getHeader("X-BizLedger-Identity"), sharedSecret, Instant.now());
        } catch (IllegalArgumentException exception) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Valid gateway identity is required");
            return;
        }

        String roles = String.join(",", identity.roles());
        String permissions = String.join(",", identity.permissions());
        if (!sameHeaderIfPresent(request, "X-User-Id", identity.userId())
                || !sameHeaderIfPresent(request, "X-Tenant-Id", identity.tenantId())
                || !sameHeaderIfPresent(request, "X-Roles", roles)
                || !sameHeaderIfPresent(request, "X-Permissions", permissions)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Conflicting identity headers");
            return;
        }

        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        identity.roles().forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        identity.permissions().forEach(permission -> authorities.add(new SimpleGrantedAuthority(permission)));
        InternalUser principal = new InternalUser(identity.userId(), identity.tenantId(), identity.email(), roles,
                permissions);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, authorities));

        filterChain.doFilter(new TrustedIdentityRequestWrapper(request, identity, roles, permissions), response);
    }

    private boolean sameHeaderIfPresent(HttpServletRequest request, String name, String trustedValue) {
        List<String> received = Collections.list(request.getHeaders(name));
        return received.isEmpty() || received.stream().allMatch(trustedValue::equals);
    }

    private static final class TrustedIdentityRequestWrapper extends HttpServletRequestWrapper {
        private final GatewayIdentityContext identity;
        private final String roles;
        private final String permissions;

        private TrustedIdentityRequestWrapper(HttpServletRequest request, GatewayIdentityContext identity,
                String roles, String permissions) {
            super(request);
            this.identity = identity;
            this.roles = roles;
            this.permissions = permissions;
        }

        @Override
        public String getHeader(String name) {
            if (name.equalsIgnoreCase("X-User-Id")) return identity.userId();
            if (name.equalsIgnoreCase("X-Tenant-Id")) return identity.tenantId();
            if (name.equalsIgnoreCase("X-Roles")) return roles;
            if (name.equalsIgnoreCase("X-Permissions")) return permissions;
            return super.getHeader(name);
        }

        @Override
        public java.util.Enumeration<String> getHeaders(String name) {
            if (name.equalsIgnoreCase("X-User-Id")) return Collections.enumeration(List.of(identity.userId()));
            if (name.equalsIgnoreCase("X-Tenant-Id")) return Collections.enumeration(List.of(identity.tenantId()));
            if (name.equalsIgnoreCase("X-Roles")) return Collections.enumeration(List.of(roles));
            if (name.equalsIgnoreCase("X-Permissions")) return Collections.enumeration(List.of(permissions));
            return super.getHeaders(name);
        }
    }

    public record InternalUser(String userId, String tenantId, String email, String roles, String permissions) { }

    private boolean isPublicPath(String path) {
        return path.startsWith("/swagger-ui")
                || path.contains("/v3/api-docs")
                || path.startsWith("/swagger-resources")
                || path.startsWith("/webjars")
                || path.startsWith("/actuator/health")
                || path.startsWith("/actuator/info")
                || path.equals("/actuator/prometheus");
    }
}
