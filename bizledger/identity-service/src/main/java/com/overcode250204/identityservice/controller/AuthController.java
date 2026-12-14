package com.overcode250204.identityservice.controller;

import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.identityservice.annotation.CurrentUser;
import com.overcode250204.identityservice.config.web.AuthCookieService;
import com.overcode250204.identityservice.dto.auth.AuthResponse;
import com.overcode250204.identityservice.dto.auth.MfaLoginChallengeVerifyRequest;
import com.overcode250204.identityservice.dto.auth.LoginRequest;
import com.overcode250204.identityservice.dto.auth.MeResponse;
import com.overcode250204.identityservice.dto.auth.RegisterTenantRequest;
import com.overcode250204.identityservice.entity.AuthenticatedUser;
import com.overcode250204.identityservice.service.IAuthService;
import com.overcode250204.identityservice.service.impl.MfaLoginChallengeService;
import com.overcode250204.identityservice.exception.InvalidRefreshTokenException;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    private final IAuthService authService;
    private final AuthCookieService authCookieService;
    private final MfaLoginChallengeService mfaLoginChallengeService;

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        AuthResponse auth = authService.login(request);
        if (auth.mfaRequired()) {
            authCookieService.clearRefreshToken(response);
        } else {
            authCookieService.setRefreshToken(response, auth.refreshToken());
        }
        return ApiResponse.success(auth);
    }

    @PostMapping("/mfa/challenge/verify")
    public ApiResponse<AuthResponse> verifyLoginMfa(
            @Valid @RequestBody MfaLoginChallengeVerifyRequest request,
            HttpServletResponse response) {
        AuthResponse auth = mfaLoginChallengeService.verify(request.challengeId(), request.code());
        authCookieService.setRefreshToken(response, auth.refreshToken());
        return ApiResponse.success(auth);
    }

    @PostMapping("/register-tenant")
    public ApiResponse<AuthResponse> registerTenant(
            @Valid @RequestBody RegisterTenantRequest request,
            HttpServletResponse response
    ) {
        AuthResponse auth = authService.registerTenant(request);
        authCookieService.setRefreshToken(response, auth.refreshToken());
        return ApiResponse.success(auth);
    }

    @PostMapping("/refresh-token")
    public ApiResponse<AuthResponse> refresh(
            @CookieValue(name = AuthCookieService.REFRESH_COOKIE_NAME, required = false) String refreshToken,
            HttpServletResponse response) {
        try {
            AuthResponse auth = authService.refresh(refreshToken);
            authCookieService.setRefreshToken(response, auth.refreshToken());
            return ApiResponse.success(auth);
        } catch (InvalidRefreshTokenException invalidToken) {
            authCookieService.clearRefreshToken(response);
            throw invalidToken;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = AuthCookieService.REFRESH_COOKIE_NAME, required = false) String refreshToken,
            HttpServletResponse response) {
        authService.logout(refreshToken);
        authCookieService.clearRefreshToken(response);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ApiResponse<MeResponse> me(@CurrentUser AuthenticatedUser user) {
        return ApiResponse.success(authService.me(user));
    }

}
