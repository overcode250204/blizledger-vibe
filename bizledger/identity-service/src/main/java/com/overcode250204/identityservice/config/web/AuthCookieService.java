package com.overcode250204.identityservice.config.web;

import com.overcode250204.identityservice.properties.JwtProperties;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@RequiredArgsConstructor
public class AuthCookieService {
    public static final String REFRESH_COOKIE_NAME = "BIZLEDGER_REFRESH_TOKEN";
    private final JwtProperties jwtProperties;

    @Value("${bizledger.auth.refresh-cookie-secure:true}")
    private boolean secure;

    @Value("${bizledger.auth.refresh-cookie-path:/identity-service/api/v1/auth}")
    private String path;

    public void setRefreshToken(HttpServletResponse response, String token) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(token,
                Duration.ofDays(jwtProperties.refreshTokenExpirationDays())).toString());
    }

    public void clearRefreshToken(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path(path)
                .maxAge(maxAge)
                .build();
    }
}
