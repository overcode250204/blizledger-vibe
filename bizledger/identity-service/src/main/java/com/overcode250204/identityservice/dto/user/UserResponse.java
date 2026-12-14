package com.overcode250204.identityservice.dto.user;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String fullName,
        String email,
        UUID roleId,
        String status,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt) {
}
