package com.overcode250204.identityservice.config.security;

import com.overcode250204.common.web.RequestLoggingFilter;
import com.overcode250204.identityservice.filter.JwtAuthenticationFilter;
import com.overcode250204.identityservice.properties.JwtProperties;
import com.overcode250204.identityservice.properties.SsoProviderProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.time.OffsetDateTime;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({JwtProperties.class, SsoProviderProperties.class})
@RequiredArgsConstructor
@Import(RequestLoggingFilter.class)
public class SecurityConfig {
    private final static String[] PATH = {
            "/swagger-ui/**",
            "/swagger-resources/**",
            "/v3/api-docs/**",
            "/webjars/**",
            "/configuration/**",
            "/actuator/health",
            "/actuator/info",
            "/api/v1/health/**"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtAuthenticationFilter, RequestLoggingFilter requestLoggingFilter) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PATH).permitAll()
                        .requestMatchers("/internal/auth/api-keys/validate").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/login", "/api/v1/auth/register-tenant",
                                "/api/v1/auth/refresh-token", "/api/v1/auth/logout",
                                "/api/v1/auth/mfa/challenge/verify",
                                "/api/v1/auth/sso/challenge", "/api/v1/auth/sso/login",
                                "/api/v1/auth/sso/*/callback").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/auth/sso/providers", "/api/v1/auth/sso/*/authorize").permitAll()
                        .requestMatchers("/actuator/**").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(401);
                            response.setContentType("application/json");
                            response.getWriter().write("""
                                                                        {
                                                                          "success": false,
                                                                          "message": "Unauthorized",
                                                                          "data": null,
                                                                          "error": {
                                                                            "code": "UNAUTHORIZED",
                                                                            "detail": "Authentication is required",
                                                                            "validationErrors": null
                                                                          },
                                                                          "timestamp": "%s"
                                                                        }
                                                                        """.formatted(OffsetDateTime.now()));
                        }))
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

}
