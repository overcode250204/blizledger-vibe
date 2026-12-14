package com.overcode250204.identityservice.dto.apikey;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * CreateApiKeyRequest — Request body standard input class for generating a new
 * Token Key.
 */
public record CreateApiKeyRequest(
        @NotBlank @Size(max = 100) String name,
        @NotEmpty @Size(max = 50) List<@NotBlank @Size(max = 128) String> scopes,
        OffsetDateTime expiresAt) {

    public CreateApiKeyRequest(String name, List<String> scopes) {
        this(name, scopes, null);
    }
}
