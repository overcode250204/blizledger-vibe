package com.overcode250204.identityservice.dto.apikey;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * ApiKeyDto — Data transfer object representing active API key metadata.
 */
public record ApiKeyDto(
        UUID id,
        String name,
        String prefix,
        List<String> scopes,
        String status,
        OffsetDateTime lastUsedAt,
        OffsetDateTime createdAt,
        OffsetDateTime expiresAt) {

    public ApiKeyDto(UUID id, String name, String prefix, List<String> scopes, String status,
                     OffsetDateTime lastUsedAt, OffsetDateTime createdAt) {
        this(id, name, prefix, scopes, status, lastUsedAt, createdAt, null);
    }
}
