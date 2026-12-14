package com.overcode250204.inventoryservice.service.impl;

import com.overcode250204.inventoryservice.entity.InventoryItem;
import com.overcode250204.inventoryservice.entity.StockReservation;
import com.overcode250204.inventoryservice.outbox.OutboxHelper;
import com.overcode250204.inventoryservice.repository.InventoryItemRepository;
import com.overcode250204.inventoryservice.repository.StockMovementRepository;
import com.overcode250204.inventoryservice.repository.StockReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.TransientDataAccessResourceException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceImplTest {

    @Mock
    private InventoryItemRepository inventoryRepository;
    @Mock
    private StockReservationRepository reservationRepository;
    @Mock
    private StockMovementRepository stockMovementRepository;
    @Mock
    private OutboxHelper outboxHelper;
    @Mock
    private InventoryReservationFailurePublisher failurePublisher;

    private InventoryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new InventoryServiceImpl(inventoryRepository, reservationRepository,
                stockMovementRepository, outboxHelper, failurePublisher);
    }

    @Test
    void reserveUsesLockedTenantInventoryAndPersistsExpiry() {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        InventoryItem item = inventory(tenantId, productId, 8, 1);
        when(inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId))
                .thenReturn(Optional.of(item));
        OffsetDateTime before = OffsetDateTime.now();

        StockReservation result = service.reserve(tenantId, productId, 3, 120);

        ArgumentCaptor<StockReservation> captor = ArgumentCaptor.forClass(StockReservation.class);
        verify(reservationRepository).save(captor.capture());
        StockReservation saved = captor.getValue();
        assertEquals("RESERVED", saved.getStatus());
        assertNotNull(saved.getExpiresAt());
        assertFalse(saved.getExpiresAt().isBefore(before.plusSeconds(119)));
        assertTrue(saved.getExpiresAt().isBefore(before.plusSeconds(121)));
        assertSame(saved, result);
        assertEquals(5, item.getAvailableQty());
        assertEquals(4, item.getReservedQty());
        verify(inventoryRepository).findByTenantIdAndProductIdForUpdate(tenantId, productId);
    }

    @Test
    void reserveRejectsNonPositiveQuantityBeforeReadingInventory() {
        assertThrows(IllegalArgumentException.class,
                () -> service.reserve(UUID.randomUUID(), UUID.randomUUID(), 0, 60));
        verifyNoInteractions(inventoryRepository, reservationRepository, stockMovementRepository,
                outboxHelper, failurePublisher);
    }

    @Test
    void duplicateSagaReservationReplaysSuccessWithoutSubtractingStockAgain() {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        StockReservation existing = StockReservation.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .orderId(orderId)
                .productId(productId)
                .quantity(2)
                .status("RESERVED")
                .build();
        when(reservationRepository.findByTenantIdAndOrderId(tenantId, orderId)).thenReturn(List.of(existing));

        service.reserveStock(tenantId, orderId,
                List.of(java.util.Map.of("productId", productId.toString(), "quantity", 2)), "trace-1");

        verifyNoInteractions(inventoryRepository, stockMovementRepository);
        verify(reservationRepository, never()).save(any());
        verify(outboxHelper).saveEvent(eq("inventory.events"), eq("inventory.reserved"),
                eq("inventory-service-java"), eq(tenantId), eq("trace-1"), anyMap());
    }

    @Test
    void sagaReservationPersistsMovementAndConfiguredDefaultExpiry() {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        InventoryItem item = inventory(tenantId, productId, 8, 0);
        when(reservationRepository.findByTenantIdAndOrderId(tenantId, orderId)).thenReturn(List.of());
        when(inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId))
                .thenReturn(Optional.of(item));
        OffsetDateTime before = OffsetDateTime.now();

        service.reserveStock(tenantId, orderId,
                List.of(java.util.Map.of("productId", productId.toString(), "quantity", 2)), "trace-2");

        ArgumentCaptor<StockReservation> reservation = ArgumentCaptor.forClass(StockReservation.class);
        verify(reservationRepository).save(reservation.capture());
        assertNotNull(reservation.getValue().getExpiresAt());
        assertFalse(reservation.getValue().getExpiresAt().isBefore(before.plusSeconds(1_799)));
        assertTrue(reservation.getValue().getExpiresAt().isBefore(before.plusSeconds(1_801)));
        verify(stockMovementRepository).save(argThat(movement -> "RESERVE".equals(movement.getMovementType())));
        verify(outboxHelper).saveEvent(eq("inventory.events"), eq("inventory.reserved"),
                eq("inventory-service-java"), eq(tenantId), eq("trace-2"), anyMap());
    }

    @Test
    void transientDatabaseFailureIsRetriedWithoutPublishingTerminalFailureEvent() {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(reservationRepository.findByTenantIdAndOrderId(tenantId, orderId)).thenReturn(List.of());
        when(inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId))
                .thenThrow(new TransientDataAccessResourceException("temporary database outage"));

        assertThrows(TransientDataAccessResourceException.class, () -> service.reserveStock(
                tenantId,
                orderId,
                List.of(java.util.Map.of("productId", productId.toString(), "quantity", 1)),
                "trace-transient"));

        verifyNoInteractions(failurePublisher);
        verifyNoInteractions(outboxHelper);
    }

    @Test
    void expiredReservationReturnsStockAndEmitsOutboxEventOnce() {
        UUID tenantId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID reservationId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        StockReservation reservation = StockReservation.builder()
                .id(reservationId)
                .tenantId(tenantId)
                .orderId(UUID.randomUUID())
                .productId(productId)
                .quantity(2)
                .status("RESERVED")
                .expiresAt(now.minusSeconds(1))
                .build();
        InventoryItem item = inventory(tenantId, productId, 4, 2);
        when(reservationRepository.findTop100ByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
                eq("RESERVED"), any(OffsetDateTime.class))).thenReturn(List.of(reservation));
        when(reservationRepository.findByTenantIdAndIdForUpdate(tenantId, reservationId))
                .thenReturn(Optional.of(reservation));
        when(inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId))
                .thenReturn(Optional.of(item));

        service.expireReservations();

        assertEquals("EXPIRED", reservation.getStatus());
        assertEquals(6, item.getAvailableQty());
        assertEquals(0, item.getReservedQty());
        verify(stockMovementRepository).save(argThat(movement -> "EXPIRE".equals(movement.getMovementType())));
        verify(outboxHelper).saveEvent(eq("inventory.events"), eq("inventory.reservation_expired"),
                eq("inventory-service-java"), eq(tenantId), isNull(), anyMap());
    }

    @Test
    void completedReservationCannotBeReleasedBackIntoAvailableStock() {
        UUID tenantId = UUID.randomUUID();
        UUID reservationId = UUID.randomUUID();
        StockReservation reservation = StockReservation.builder()
                .id(reservationId)
                .tenantId(tenantId)
                .orderId(UUID.randomUUID())
                .productId(UUID.randomUUID())
                .quantity(2)
                .status("COMPLETED")
                .build();
        when(reservationRepository.findByTenantIdAndIdForUpdate(tenantId, reservationId))
                .thenReturn(Optional.of(reservation));

        assertThrows(IllegalStateException.class, () -> service.releaseReservation(tenantId, reservationId));
        verifyNoInteractions(inventoryRepository);
    }

    private InventoryItem inventory(UUID tenantId, UUID productId, int available, int reserved) {
        return InventoryItem.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(productId)
                .sku("SKU-TEST")
                .availableQty(available)
                .reservedQty(reserved)
                .build();
    }
}
