package com.overcode250204.catalogservice.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record PricingTierResponse(
        UUID id,
        UUID tenantId,
        UUID productId,
        int minQuantity,
        BigDecimal unitPrice,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
