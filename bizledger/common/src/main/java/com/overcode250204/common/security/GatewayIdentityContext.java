package com.overcode250204.common.security;

import java.util.List;

public record GatewayIdentityContext(
        String userId,
        String tenantId,
        String email,
        List<String> roles,
        List<String> permissions,
        long issuedAtEpochSecond) {
    public GatewayIdentityContext {
        roles = roles == null ? List.of() : List.copyOf(roles);
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}
