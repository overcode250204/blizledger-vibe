package com.overcode250204.identityservice.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MfaLoginChallengeVerifyRequest(
        @NotBlank @Size(min = 43, max = 43) String challengeId,
        @NotBlank @Pattern(regexp = "\\d{6}") String code) {
}
