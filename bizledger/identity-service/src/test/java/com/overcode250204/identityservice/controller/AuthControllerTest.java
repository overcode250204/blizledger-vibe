package com.overcode250204.identityservice.controller;

import com.overcode250204.identityservice.config.web.AuthCookieService;
import com.overcode250204.identityservice.dto.auth.AuthResponse;
import com.overcode250204.identityservice.service.IAuthService;
import com.overcode250204.identityservice.testutil.JwtTestKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthControllerTest {
    private IAuthService authService;
    private AuthCookieService cookieService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        authService = mock(IAuthService.class);
        cookieService = new AuthCookieService(JwtTestKeys.properties("bizledger", 60, 7));
        ReflectionTestUtils.setField(cookieService, "secure", true);
        ReflectionTestUtils.setField(cookieService, "path", "/identity-service/api/v1/auth");
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(authService, cookieService)).build();
    }

    @Test
    void loginReturnsAccessTokenButSetsRefreshTokenOnlyAsHttpOnlyCookie() throws Exception {
        AuthResponse response = authResponse("opaque-refresh-secret");
        when(authService.login(any())).thenReturn(response);

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner@example.test\",\"password\":\"correct-password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("signed-access-token"))
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("BIZLEDGER_REFRESH_TOKEN=opaque-refresh-secret"),
                        org.hamcrest.Matchers.containsString("HttpOnly"),
                        org.hamcrest.Matchers.containsString("Secure"),
                        org.hamcrest.Matchers.containsString("SameSite=Lax"),
                        org.hamcrest.Matchers.containsString("Path=/identity-service/api/v1/auth"))));
    }

    @Test
    void refreshRotatesCookieAndDoesNotReturnRefreshSecretInJson() throws Exception {
        when(authService.refresh("old-refresh-secret")).thenReturn(authResponse("new-refresh-secret"));

        mvc.perform(post("/api/v1/auth/refresh-token")
                        .cookie(new jakarta.servlet.http.Cookie(AuthCookieService.REFRESH_COOKIE_NAME,
                                "old-refresh-secret")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString(
                        "BIZLEDGER_REFRESH_TOKEN=new-refresh-secret")));
    }

    @Test
    void logoutRevokesProvidedRefreshTokenAndExpiresCookie() throws Exception {
        mvc.perform(post("/api/v1/auth/logout")
                        .cookie(new jakarta.servlet.http.Cookie(AuthCookieService.REFRESH_COOKIE_NAME,
                                "refresh-secret")))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("Max-Age=0"),
                        org.hamcrest.Matchers.containsString("HttpOnly"))));
        verify(authService).logout("refresh-secret");
    }

    private static AuthResponse authResponse(String refreshToken) {
        return new AuthResponse("signed-access-token", "Bearer", UUID.randomUUID(), UUID.randomUUID(),
                "owner@example.test", "Owner", List.of("OWNER"), List.of("invoice:read"), refreshToken);
    }
}
