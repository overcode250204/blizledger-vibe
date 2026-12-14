package com.overcode250204.inventoryservice.service.impl;

import com.overcode250204.inventoryservice.entity.InventoryItem;
import com.overcode250204.inventoryservice.exception.InventoryItemNotFoundException;
import com.overcode250204.inventoryservice.exception.InsufficientStockException;
import com.overcode250204.inventoryservice.outbox.OutboxEvent;
import com.overcode250204.inventoryservice.outbox.OutboxEventRepository;
import com.overcode250204.inventoryservice.repository.InventoryItemRepository;
import com.overcode250204.inventoryservice.repository.StockReservationRepository;
import com.overcode250204.inventoryservice.service.IInventoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "bizledger.gateway.shared-secret=test-only-gateway-shared-secret-minimum-32-bytes")
class InventorySagaOutboxIntegrationTest {
    @Autowired
    private IInventoryService inventoryService;

    @Autowired
    private InventoryItemRepository inventoryRepository;

    @Autowired
    private OutboxEventRepository outboxRepository;

    @Autowired
    private StockReservationRepository reservationRepository;

    @Test
    void reservationFailureOutboxCommitsWhilePartialStockChangesRollback() {
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID firstProductId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID missingProductId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        InventoryItem firstProduct = InventoryItem.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(firstProductId)
                .sku("SKU-ROLLBACK")
                .availableQty(9)
                .reservedQty(0)
                .build();
        inventoryRepository.saveAndFlush(firstProduct);

        assertThrows(InventoryItemNotFoundException.class, () -> inventoryService.reserveStock(
                tenantId,
                orderId,
                List.of(
                        Map.of("productId", firstProductId.toString(), "quantity", 2),
                        Map.of("productId", missingProductId.toString(), "quantity", 1)),
                "trace-reserve-failure"));

        InventoryItem persisted = inventoryRepository.findByTenantIdAndProductId(tenantId, firstProductId)
                .orElseThrow();
        assertEquals(9, persisted.getAvailableQty(), "partial stock decrement must roll back");
        assertEquals(0, persisted.getReservedQty());

        List<OutboxEvent> failures = outboxRepository.findAll().stream()
                .filter(event -> "inventory.reserve_failed".equals(event.getEventType()))
                .filter(event -> event.getPayload().contains(orderId.toString()))
                .toList();
        assertEquals(1, failures.size(), "the failure callback must survive the stock transaction rollback");
        assertEquals("PENDING", failures.getFirst().getStatus());
        assertEquals("inventory.events", failures.getFirst().getTopic());
    }

    @Test
    void competingReservationsCannotOversellAvailableStock() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID firstOrderId = UUID.randomUUID();
        UUID secondOrderId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(InventoryItem.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(productId)
                .sku("SKU-COMPETING-RESERVATIONS")
                .availableQty(5)
                .reservedQty(0)
                .build());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> attemptReservation(
                    tenantId, firstOrderId, productId, ready, start));
            var second = executor.submit(() -> attemptReservation(
                    tenantId, secondOrderId, productId, ready, start));
            assertTrue(ready.await(5, TimeUnit.SECONDS), "both reservation attempts should be ready");
            start.countDown();

            boolean firstSucceeded = first.get(10, TimeUnit.SECONDS);
            boolean secondSucceeded = second.get(10, TimeUnit.SECONDS);
            assertTrue(firstSucceeded ^ secondSucceeded, "exactly one order should reserve the available stock");

            InventoryItem persisted = inventoryRepository.findByTenantIdAndProductId(tenantId, productId)
                    .orElseThrow();
            assertEquals(1, persisted.getAvailableQty());
            assertEquals(4, persisted.getReservedQty());
            UUID succeededOrderId = firstSucceeded ? firstOrderId : secondOrderId;
            UUID failedOrderId = firstSucceeded ? secondOrderId : firstOrderId;
            assertEquals(1, reservationRepository.findByTenantIdAndOrderId(tenantId, succeededOrderId).size());
            assertEquals(0, reservationRepository.findByTenantIdAndOrderId(tenantId, failedOrderId).size());
            assertEquals(1, outboxRepository.findAll().stream()
                    .filter(event -> "inventory.reserve_failed".equals(event.getEventType()))
                    .filter(event -> event.getPayload().contains(failedOrderId.toString()))
                    .count());
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private boolean attemptReservation(UUID tenantId, UUID orderId, UUID productId,
                                       CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Timed out waiting to start the competing reservation test");
        }
        try {
            inventoryService.reserveStock(tenantId, orderId,
                    List.of(Map.of("productId", productId.toString(), "quantity", 4)), "trace-competing");
            return true;
        } catch (InsufficientStockException expected) {
            return false;
        }
    }
}
