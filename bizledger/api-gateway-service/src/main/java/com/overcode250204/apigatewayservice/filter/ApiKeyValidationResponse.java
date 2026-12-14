package com.overcode250204.apigatewayservice.filter;

import java.util.List;
import java.util.UUID;

public record ApiKeyValidationResponse(UUID userId, UUID tenantId, String email, List<String> permissions) {
}
