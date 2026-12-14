package com.overcode250204.paymentservice.repository;

import com.overcode250204.paymentservice.entity.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Optional<Invoice> findByOrderId(UUID orderId);

    Optional<Invoice> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invoice from Invoice invoice where invoice.orderId = :orderId and invoice.tenantId = :tenantId")
    Optional<Invoice> findByOrderIdAndTenantIdForUpdate(
            @Param("orderId") UUID orderId,
            @Param("tenantId") UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invoice from Invoice invoice where invoice.id = :invoiceId and invoice.tenantId = :tenantId")
    Optional<Invoice> findByIdAndTenantIdForUpdate(
            @Param("invoiceId") UUID invoiceId,
            @Param("tenantId") UUID tenantId);

    List<Invoice> findByTenantId(UUID tenantId);
}
