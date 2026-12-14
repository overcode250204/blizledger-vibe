package com.overcode250204.inventoryservice.service.impl;

import com.overcode250204.inventoryservice.exception.InventoryItemNotFoundException;
import com.overcode250204.inventoryservice.exception.InsufficientStockException;
import com.overcode250204.inventoryservice.entity.InventoryItem;
import com.overcode250204.inventoryservice.entity.StockMovement;
import com.overcode250204.inventoryservice.entity.StockReservation;
import com.overcode250204.inventoryservice.repository.InventoryItemRepository;
import com.overcode250204.inventoryservice.outbox.OutboxHelper;
import com.overcode250204.inventoryservice.repository.StockMovementRepository;
import com.overcode250204.inventoryservice.repository.StockReservationRepository;
import com.overcode250204.inventoryservice.service.IInventoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class InventoryServiceImpl implements IInventoryService {

    private static final int MAX_RESERVATION_TTL_SECONDS = 86_400;
    private static final int DEFAULT_SAGA_RESERVATION_TTL_SECONDS = 1_800;

    private final InventoryItemRepository inventoryRepository;
    private final StockReservationRepository reservationRepository;
    private final StockMovementRepository stockMovementRepository;
    private final OutboxHelper outboxHelper;
    private final InventoryReservationFailurePublisher failurePublisher;

    @Value("${inventory.saga.reservation-ttl-seconds:1800}")
    private int sagaReservationTtlSeconds = DEFAULT_SAGA_RESERVATION_TTL_SECONDS;

    @Override
    @Transactional
    public void reserveStock(UUID tenantId, UUID orderId, List<Map<String, Object>> items, String traceId) {
        log.info("[Saga Participant] Reserving stock for order={} tenant={}", orderId, tenantId);

        try {
            if (items == null || items.isEmpty()) {
                throw new IllegalArgumentException("At least one order item is required");
            }
            Map<UUID, Integer> requestedQuantities = new TreeMap<>();
            for (Map<String, Object> item : items) {
                Object rawProductId = item == null ? null : item.get("productId");
                Object rawQuantity = item == null ? null : item.get("quantity");
                if (!(rawProductId instanceof String productIdValue)
                        || !(rawQuantity instanceof Number quantityValue)) {
                    throw new IllegalArgumentException("Each item requires a productId and numeric quantity");
                }
                UUID productId = UUID.fromString(productIdValue);
                int qty = Math.toIntExact(quantityValue.longValue());
                if (qty <= 0) {
                    throw new IllegalArgumentException("Reservation quantity must be greater than zero");
                }
                requestedQuantities.merge(productId, qty, Math::addExact);
            }

            List<StockReservation> existing = reservationRepository.findByTenantIdAndOrderId(tenantId, orderId);
            if (!existing.isEmpty()) {
                boolean exactReplay = existing.size() == requestedQuantities.size()
                        && existing.stream().allMatch(reservation ->
                                Objects.equals(requestedQuantities.get(reservation.getProductId()),
                                                reservation.getQuantity()));
                if (!exactReplay) {
                    throw new IllegalStateException("Order has an incomplete or mismatched reservation set");
                }
                if (existing.stream().allMatch(reservation -> "RESERVED".equals(reservation.getStatus()))) {
                    publishOutboxEvent(tenantId, "inventory.reserved", orderId, traceId, Map.of(
                            "orderId", orderId.toString(),
                            "tenantId", tenantId.toString()));
                }
                return;
            }

            if (sagaReservationTtlSeconds < 1 || sagaReservationTtlSeconds > MAX_RESERVATION_TTL_SECONDS) {
                throw new IllegalStateException("Saga reservation TTL must be between 1 and "
                        + MAX_RESERVATION_TTL_SECONDS + " seconds");
            }

            for (Map.Entry<UUID, Integer> request : requestedQuantities.entrySet()) {
                UUID productId = request.getKey();
                int qty = request.getValue();

                InventoryItem invItem = inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId)
                        .orElseThrow(() -> new InventoryItemNotFoundException(productId));

                if (invItem.getAvailableQty() < qty) {
                    throw new InsufficientStockException(productId, invItem.getSku(),
                            invItem.getAvailableQty(), qty);
                }

                invItem.setAvailableQty(invItem.getAvailableQty() - qty);
                invItem.setReservedQty(invItem.getReservedQty() + qty);
                inventoryRepository.save(invItem);

                StockMovement movement = StockMovement.builder()
                        .id(UUID.randomUUID())
                        .tenantId(tenantId)
                        .productId(productId)
                        .movementType("RESERVE")
                        .quantity(qty)
                        .referenceId(orderId.toString())
                        .createdAt(OffsetDateTime.now())
                        .build();
                stockMovementRepository.save(movement);

                StockReservation reservation = StockReservation.builder()
                        .id(UUID.randomUUID())
                        .tenantId(tenantId)
                        .orderId(orderId)
                        .productId(productId)
                        .quantity(qty)
                        .status("RESERVED")
                        .expiresAt(OffsetDateTime.now().plus(sagaReservationTtlSeconds, ChronoUnit.SECONDS))
                        .build();
                reservationRepository.save(reservation);
            }

            publishOutboxEvent(tenantId, "inventory.reserved", orderId, traceId, Map.of(
                    "orderId", orderId.toString(),
                    "tenantId", tenantId.toString()));

        } catch (Exception ex) {
            log.error("[Saga Participant] Stock reservation failed for order={}", orderId, ex);

            if (isTerminalReservationFailure(ex)) {
                try {
                    failurePublisher.publishReserveFailed(tenantId, orderId, traceId,
                            ex.getMessage() == null ? "Stock reservation failed" : ex.getMessage());
                } catch (RuntimeException publishFailure) {
                    ex.addSuppressed(publishFailure);
                    log.error("Failed to persist inventory.reserve_failed for order={}", orderId, publishFailure);
                }
            } else {
                log.warn("Reservation failure appears transient; allowing broker retry without failure event for order={}",
                        orderId);
            }

            throw ex;
        }
    }

    @Override
    @Transactional
    public void releaseStock(UUID tenantId, UUID orderId, String traceId) {
        log.info("[Saga Participant] Releasing stock reservations for order={} tenant={}", orderId, tenantId);

        List<StockReservation> reservations = reservationRepository.findByTenantIdAndOrderId(tenantId, orderId);
        for (StockReservation res : reservations) {
            if (!"RESERVED".equals(res.getStatus()))
                continue;

            InventoryItem invItem = inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, res.getProductId())
                    .orElseThrow(() -> new InventoryItemNotFoundException(res.getProductId()));

            invItem.setAvailableQty(invItem.getAvailableQty() + res.getQuantity());
            decrementReserved(invItem, res.getQuantity());
            inventoryRepository.save(invItem);

            res.setStatus("RELEASED");
            reservationRepository.save(res);
        }

        publishOutboxEvent(tenantId, "inventory.released", orderId, traceId, Map.of(
                "orderId", orderId.toString(),
                "tenantId", tenantId.toString()));
    }

    @Override
    @Transactional
    public void commitStock(UUID tenantId, UUID orderId) {
        log.info("[Saga Participant] Committing stock reservations for order={} tenant={}", orderId, tenantId);

        List<StockReservation> reservations = reservationRepository.findByTenantIdAndOrderId(tenantId, orderId);
        for (StockReservation res : reservations) {
            if (!"RESERVED".equals(res.getStatus()))
                continue;

            InventoryItem invItem = inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, res.getProductId())
                    .orElseThrow(() -> new InventoryItemNotFoundException(res.getProductId()));

            decrementReserved(invItem, res.getQuantity());
            inventoryRepository.save(invItem);

            res.setStatus("COMPLETED");
            reservationRepository.save(res);
        }
    }

    @Override
    @Transactional
    public void adjustStock(UUID tenantId, UUID productId, String sku, int qty) {
        InventoryItem item = inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId)
                .orElse(InventoryItem.builder()
                        .tenantId(tenantId)
                        .productId(productId)
                        .sku(sku)
                        .availableQty(0)
                        .reservedQty(0)
                        .build());

        item.setAvailableQty(item.getAvailableQty() + qty);
        inventoryRepository.save(item);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryItem> getInventory(UUID tenantId) {
        return inventoryRepository.findByTenantId(tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryItem getInventoryItem(UUID tenantId, UUID productId) {
        return inventoryRepository.findByTenantIdAndProductId(tenantId, productId)
                .orElseThrow(() -> new InventoryItemNotFoundException(productId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<InventoryItem> getLowStock(UUID tenantId) {
        return inventoryRepository.findByTenantId(tenantId).stream()
                .filter(i -> i.getAvailableQty() <= 10)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockReservation> getReservations(UUID tenantId) {
        return reservationRepository.findByTenantId(tenantId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAdjustments(UUID tenantId) {
        return stockMovementRepository.findByTenantId(tenantId).stream()
                .filter(m -> "ADJUST".equalsIgnoreCase(m.getMovementType()))
                .map(m -> {
                    Map<String, Object> map = new java.util.HashMap<>();
                    map.put("id", m.getId().toString());
                    map.put("productId", m.getProductId().toString());
                    map.put("delta", m.getQuantity());
                    map.put("reason", m.getReferenceId() == null ? "Manual Correction" : m.getReferenceId());
                    map.put("createdAt", m.getCreatedAt().toString());
                    map.put("actor", "Minh Tran");
                    return map;
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public InventoryItem adjust(UUID tenantId, UUID productId, int delta, String reason) {
        if (delta == 0) {
            throw new IllegalArgumentException("Adjustment delta must not be zero");
        }

        InventoryItem item = inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId)
                .orElse(InventoryItem.builder()
                        .id(UUID.randomUUID())
                        .tenantId(tenantId)
                        .productId(productId)
                        .sku("SKU-" + productId.toString().substring(0, 8).toUpperCase())
                        .availableQty(0)
                        .reservedQty(0)
                        .build());

        if (item.getAvailableQty() + delta < 0) {
            throw new IllegalArgumentException("Adjustment cannot reduce available stock below zero");
        }
        item.setAvailableQty(item.getAvailableQty() + delta);
        inventoryRepository.save(item);

        StockMovement movement = StockMovement.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(productId)
                .movementType("ADJUST")
                .quantity(delta)
                .referenceId(reason)
                .createdAt(OffsetDateTime.now())
                .build();
        stockMovementRepository.save(movement);

        return item;
    }

    @Override
    @Transactional
    public StockReservation reserve(UUID tenantId, UUID productId, int qty, int ttlSeconds) {
        if (qty <= 0) {
            throw new IllegalArgumentException("Reservation quantity must be greater than zero");
        }
        if (ttlSeconds <= 0 || ttlSeconds > MAX_RESERVATION_TTL_SECONDS) {
            throw new IllegalArgumentException("Reservation TTL must be between 1 and "
                    + MAX_RESERVATION_TTL_SECONDS + " seconds");
        }

        InventoryItem item = inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, productId)
                .orElseThrow(() -> new InventoryItemNotFoundException(productId));

        if (item.getAvailableQty() < qty) {
            throw new InsufficientStockException(productId, item.getSku(), item.getAvailableQty(), qty);
        }

        item.setAvailableQty(item.getAvailableQty() - qty);
        item.setReservedQty(item.getReservedQty() + qty);
        inventoryRepository.save(item);

        StockReservation reservation = StockReservation.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .orderId(UUID.randomUUID())
                .productId(productId)
                .quantity(qty)
                .status("RESERVED")
                .expiresAt(OffsetDateTime.now().plus(ttlSeconds, ChronoUnit.SECONDS))
                .createdAt(OffsetDateTime.now())
                .build();
        reservationRepository.save(reservation);

        StockMovement movement = StockMovement.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(productId)
                .movementType("RESERVE")
                .quantity(qty)
                .referenceId(reservation.getId().toString())
                .createdAt(OffsetDateTime.now())
                .build();
        stockMovementRepository.save(movement);

        return reservation;
    }

    @Override
    @Transactional
    public StockReservation releaseReservation(UUID tenantId, UUID reservationId) {
        StockReservation reservation = reservationRepository.findByTenantIdAndIdForUpdate(tenantId, reservationId)
                .orElseThrow(() -> new com.overcode250204.inventoryservice.exception.StockReservationNotFoundException(
                        reservationId));

        if ("RELEASED".equalsIgnoreCase(reservation.getStatus())
                || "EXPIRED".equalsIgnoreCase(reservation.getStatus())) {
            return reservation;
        }
        if (!"RESERVED".equalsIgnoreCase(reservation.getStatus())) {
            throw new IllegalStateException("Only active reservations can be released");
        }

        InventoryItem item = inventoryRepository.findByTenantIdAndProductIdForUpdate(tenantId, reservation.getProductId())
                .orElseThrow(() -> new InventoryItemNotFoundException(reservation.getProductId()));

        item.setAvailableQty(item.getAvailableQty() + reservation.getQuantity());
        decrementReserved(item, reservation.getQuantity());
        inventoryRepository.save(item);

        reservation.setStatus("RELEASED");
        reservation.setUpdatedAt(OffsetDateTime.now());
        reservationRepository.save(reservation);

        StockMovement movement = StockMovement.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(reservation.getProductId())
                .movementType("RELEASE")
                .quantity(reservation.getQuantity())
                .referenceId(reservation.getId().toString())
                .createdAt(OffsetDateTime.now())
                .build();
        stockMovementRepository.save(movement);

        return reservation;
    }

    @Override
    @Transactional
    public void expireReservations() {
        OffsetDateTime now = OffsetDateTime.now();
        List<StockReservation> due = reservationRepository
                .findTop100ByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc("RESERVED", now);

        due.stream()
                .sorted(Comparator.comparing(StockReservation::getExpiresAt))
                .forEach(candidate -> expireReservation(candidate.getTenantId(), candidate.getId(), now));
    }

    private void expireReservation(UUID tenantId, UUID reservationId, OffsetDateTime now) {
        StockReservation reservation = reservationRepository
                .findByTenantIdAndIdForUpdate(tenantId, reservationId)
                .orElse(null);
        if (reservation == null || !"RESERVED".equals(reservation.getStatus())
                || reservation.getExpiresAt() == null || reservation.getExpiresAt().isAfter(now)) {
            return;
        }

        InventoryItem item = inventoryRepository
                .findByTenantIdAndProductIdForUpdate(tenantId, reservation.getProductId())
                .orElseThrow(() -> new InventoryItemNotFoundException(reservation.getProductId()));
        item.setAvailableQty(item.getAvailableQty() + reservation.getQuantity());
        decrementReserved(item, reservation.getQuantity());
        inventoryRepository.save(item);

        reservation.setStatus("EXPIRED");
        reservation.setUpdatedAt(now);
        reservationRepository.save(reservation);
        stockMovementRepository.save(StockMovement.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .productId(reservation.getProductId())
                .movementType("EXPIRE")
                .quantity(reservation.getQuantity())
                .referenceId(reservation.getId().toString())
                .createdAt(now)
                .build());
        publishOutboxEvent(tenantId, "inventory.reservation_expired", reservation.getOrderId(), null, Map.of(
                "reservationId", reservation.getId().toString(),
                "orderId", reservation.getOrderId().toString(),
                "productId", reservation.getProductId().toString(),
                "tenantId", tenantId.toString()));
    }

    private void publishOutboxEvent(UUID tenantId, String eventType, UUID orderId, String traceId,
                                    Map<String, Object> data) {
        outboxHelper.saveEvent("inventory.events", eventType, "inventory-service-java", tenantId, traceId, data);
    }

    private void decrementReserved(InventoryItem item, int quantity) {
        if (item.getReservedQty() < quantity) {
            throw new IllegalStateException("Reserved stock is lower than the reservation quantity");
        }
        item.setReservedQty(item.getReservedQty() - quantity);
    }

    private boolean isTerminalReservationFailure(Exception exception) {
        return exception instanceof InventoryItemNotFoundException
                || exception instanceof InsufficientStockException
                || exception instanceof IllegalArgumentException
                || exception instanceof IllegalStateException;
    }
}
