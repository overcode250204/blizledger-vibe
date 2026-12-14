package com.overcode250204.reportingservice.repository;

import com.overcode250204.reportingservice.entity.BankFeedTransactionRecord;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BankFeedTransactionRepository extends JpaRepository<BankFeedTransactionRecord, UUID> {
    @Modifying
    @Query(value = """
            INSERT INTO bank_feed_transaction
                (id, tenant_id, provider_code, bank_transaction_id, payment_reference, amount, currency,
                 occurred_at, status, matched_payment_event_id, imported_at)
            VALUES
                (:id, :tenantId, :providerCode, :bankTransactionId, :paymentReference, :amount, :currency,
                 :occurredAt, :status, :paymentEventId, :importedAt)
            ON CONFLICT (tenant_id, provider_code, bank_transaction_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("tenantId") UUID tenantId,
            @Param("providerCode") String providerCode,
            @Param("bankTransactionId") String bankTransactionId,
            @Param("paymentReference") String paymentReference,
            @Param("amount") BigDecimal amount,
            @Param("currency") String currency,
            @Param("occurredAt") OffsetDateTime occurredAt,
            @Param("status") String status,
            @Param("paymentEventId") String paymentEventId,
            @Param("importedAt") OffsetDateTime importedAt);

    Optional<BankFeedTransactionRecord> findByIdAndTenantId(UUID id, UUID tenantId);

    List<BankFeedTransactionRecord> findByTenantIdOrderByOccurredAtDesc(UUID tenantId, Pageable pageable);

    List<BankFeedTransactionRecord> findByTenantIdAndStatusOrderByOccurredAtDesc(
            UUID tenantId, String status, Pageable pageable);

    long countByTenantIdAndStatus(UUID tenantId, String status);
}
