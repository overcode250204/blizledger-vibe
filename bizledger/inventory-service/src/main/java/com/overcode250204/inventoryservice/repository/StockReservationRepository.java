package com.overcode250204.inventoryservice.repository;

import com.overcode250204.inventoryservice.entity.StockReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {
    List<StockReservation> findByOrderId(UUID orderId);

    List<StockReservation> findByTenantIdAndOrderId(UUID tenantId, UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StockReservation r where r.tenantId = :tenantId and r.id = :reservationId")
    Optional<StockReservation> findByTenantIdAndIdForUpdate(
            @Param("tenantId") UUID tenantId,
            @Param("reservationId") UUID reservationId);

    Optional<StockReservation> findByOrderIdAndProductId(UUID orderId, UUID productId);

    List<StockReservation> findByTenantId(UUID tenantId);

    List<StockReservation> findTop100ByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
            String status, OffsetDateTime expiresAt);
}
