package com.overcode250204.identityservice.dto.apikey;

import java.util.List;
import java.util.UUID;

public record ApiKeyAuthenticationResponse(
        UUID userId,
        UUID tenantId,
        String email,
        List<String> permissions) {
}
