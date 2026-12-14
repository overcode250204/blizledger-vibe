package com.overcode250204.orderservice.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID tenantId,
        UUID customerId,
        String currency,
        BigDecimal totalAmount,
        String status,
        List<OrderItemDto> items,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        UUID createdBy,
        int approvalLevel,
        int requiredApprovals,
        List<String> requiredApprovalRoles,
        List<OrderApprovalEntry> approvals,
        List<OrderHistoryEntry> history) {

    public OrderResponse(UUID id, UUID tenantId, UUID customerId, String currency, BigDecimal totalAmount,
            String status, List<OrderItemDto> items, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this(id, tenantId, customerId, currency, totalAmount, status, items, createdAt, updatedAt,
                null, 0, 1, List.of("MANAGER"), List.of(), List.of());
    }
}
