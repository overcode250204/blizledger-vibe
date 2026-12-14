package com.overcode250204.paymentservice.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record SandboxWebhookResponse(
        UUID id,
        UUID invoiceId,
        String provider,
        String idempotencyKey,
        String status,
        BigDecimal amount,
        OffsetDateTime createdAt) {
}
