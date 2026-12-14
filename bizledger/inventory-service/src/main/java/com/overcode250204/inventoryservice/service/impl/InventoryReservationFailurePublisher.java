package com.overcode250204.inventoryservice.service.impl;

import com.overcode250204.inventoryservice.outbox.OutboxHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/** Persists reservation failure events independently of the stock transaction being rolled back. */
@Component
@RequiredArgsConstructor
public class InventoryReservationFailurePublisher {
    private final OutboxHelper outboxHelper;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void publishReserveFailed(UUID tenantId, UUID orderId, String traceId, String reason) {
        outboxHelper.saveEvent("inventory.events", "inventory.reserve_failed", "inventory-service-java",
                tenantId, traceId, Map.of(
                        "orderId", orderId.toString(),
                        "reason", reason,
                        "tenantId", tenantId.toString()));
    }
}
