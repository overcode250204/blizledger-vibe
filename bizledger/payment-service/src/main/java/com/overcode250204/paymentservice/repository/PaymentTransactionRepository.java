package com.overcode250204.paymentservice.repository;

import com.overcode250204.paymentservice.entity.PaymentTransaction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {
    List<PaymentTransaction> findByTenantId(UUID tenantId);

    java.util.Optional<PaymentTransaction> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<PaymentTransaction> findByReferenceNo(String referenceNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select transaction from PaymentTransaction transaction where transaction.referenceNo = :referenceNo")
    Optional<PaymentTransaction> findByReferenceNoForUpdate(@Param("referenceNo") String referenceNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select transaction from PaymentTransaction transaction "
            + "where transaction.id = :paymentId and transaction.tenantId = :tenantId")
    Optional<PaymentTransaction> findByIdAndTenantIdForUpdate(
            @Param("paymentId") UUID paymentId,
            @Param("tenantId") UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select transaction from PaymentTransaction transaction "
            + "where transaction.invoiceId = :invoiceId and transaction.tenantId = :tenantId "
            + "and transaction.status = 'SUCCESS'")
    Optional<PaymentTransaction> findSuccessfulByInvoiceAndTenantForUpdate(
            @Param("invoiceId") UUID invoiceId,
            @Param("tenantId") UUID tenantId);
}
