package com.overcode250204.identityservice.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SsoAuthorizationCodeLoginRequest(
        @NotBlank String provider,
        @NotBlank @Size(max = 4096) String code,
        @NotBlank @Size(max = 256) String state,
        @NotBlank @Size(max = 256) String nonce,
        @NotBlank @Size(min = 43, max = 128) String codeVerifier) {
}
