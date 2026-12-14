package com.overcode250204.identityservice.filter;

import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.exception.AuthSessionRevocationUnavailableException;
import com.overcode250204.identityservice.service.impl.JwtTokenService;
import com.overcode250204.identityservice.service.AuthSessionRevocationStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.dao.DataAccessException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtTokenService jwtTokenService;
    private final AuthSessionRevocationStore revocationStore;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);

        String path = request.getRequestURI();

        if (isPublicPath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (authorization == null || !authorization.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }



        String token = authorization.substring("Bearer ".length());

        try {
            AuthenticatedUser user = jwtTokenService.parseToken(token);
            if (revocationStore.isRevoked(user.sessionId())) {
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }

            List<SimpleGrantedAuthority> authorities = new ArrayList<>();

            for (String role : user.roles()) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }

            for (String permission : user.permissions()) {
                authorities.add(new SimpleGrantedAuthority(permission));
            }

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(user, null, authorities);

            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (AuthSessionRevocationUnavailableException unavailable) {
            SecurityContextHolder.clearContext();
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        } catch (DataAccessException unavailable) {
            SecurityContextHolder.clearContext();
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        } catch (Exception ex) {
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
    private boolean isPublicPath(String path) {
        return path.startsWith("/swagger-ui")
                || path.contains("/v3/api-docs")
                || path.startsWith("/swagger-resources")
                || path.startsWith("/webjars")
                || path.startsWith("/api/v1/health/")
                || path.equals("/api/v1/auth/login")
                || path.equals("/api/v1/auth/mfa/challenge/verify")
                || path.equals("/api/v1/auth/register-tenant")
                || path.equals("/api/v1/auth/refresh-token")
                || path.equals("/api/v1/auth/logout")
                || path.equals("/api/v1/auth/sso/challenge")
                || path.equals("/api/v1/auth/sso/login")
                || path.equals("/api/v1/auth/sso/providers");
    }
}
