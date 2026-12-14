package com.overcode250204.orderservice.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record OrderHistoryEntry(
        String fromStatus,
        String toStatus,
        String reason,
        UUID changedBy,
        OffsetDateTime changedAt) { }
