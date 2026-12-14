package com.overcode250204.identityservice.dto.role;

import java.util.List;
import java.util.UUID;

public record RoleResponse(
        UUID id,
        String code,
        String name,
        String description,
        List<String> permissions,
        boolean systemDefined) {
}
