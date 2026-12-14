package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.bankfeed.BankFeedTransaction;
import com.overcode250204.reportingservice.dto.BankFeedImportSummary;
import com.overcode250204.reportingservice.dto.ManualBankReconciliationRequest;
import com.overcode250204.reportingservice.entity.BankFeedAuditEvent;
import com.overcode250204.reportingservice.entity.BankFeedTransactionRecord;
import com.overcode250204.reportingservice.entity.ReportingEvent;
import com.overcode250204.reportingservice.repository.BankFeedAuditRepository;
import com.overcode250204.reportingservice.repository.BankFeedTransactionRepository;
import com.overcode250204.reportingservice.repository.ReportingEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BankFeedImportService {
    private static final String PAYMENT_SUCCESS = "payment.succeeded";

    private final BankFeedTransactionRepository transactionRepository;
    private final BankFeedAuditRepository auditRepository;
    private final ReportingEventRepository reportingEventRepository;

    @Transactional
    public BankFeedImportSummary importPage(
            UUID tenantId, UUID actorUserId, String providerCode, List<BankFeedTransaction> source, String cursor) {
        validateProviderCode(providerCode);
        int imported = 0;
        int duplicates = 0;
        int unmatched = 0;
        int mismatched = 0;
        OffsetDateTime importedAt = OffsetDateTime.now(ZoneOffset.UTC);

        for (BankFeedTransaction bankTransaction : source) {
            validate(bankTransaction);
            String reference = normalizeReference(bankTransaction.paymentReference());
            String currency = bankTransaction.currency().trim().toUpperCase(Locale.ROOT);
            ReportingEvent paymentEvent = reference == null ? null
                    : reportingEventRepository.findFirstByTenantIdAndReferenceNoAndEventTypeOrderByOccurredAtDesc(
                            tenantId, reference, PAYMENT_SUCCESS).orElse(null);
            String status = paymentEvent == null ? "UNMATCHED"
                    : sameAmountAndCurrency(bankTransaction.amount(), currency, paymentEvent) ? "MATCHED" : "MISMATCH";
            String paymentEventId = paymentEvent == null ? null : paymentEvent.getEventId();

            int inserted = transactionRepository.insertIfAbsent(
                    UUID.randomUUID(), tenantId, providerCode, bankTransaction.transactionId().trim(),
                    reference, bankTransaction.amount(), currency, bankTransaction.occurredAt(), status,
                    paymentEventId, importedAt);
            if (inserted == 0) {
                duplicates++;
                continue;
            }
            imported++;
            if ("UNMATCHED".equals(status)) unmatched++;
            if ("MISMATCH".equals(status)) mismatched++;
        }

        auditRepository.save(BankFeedAuditEvent.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .providerCode(providerCode)
                .action("SYNC")
                .actorUserId(actorUserId)
                .fetchedCount(source.size())
                .importedCount(imported)
                .duplicateCount(duplicates)
                .unmatchedCount(unmatched)
                .mismatchCount(mismatched)
                .cursor(cursor)
                .occurredAt(importedAt)
                .build());
        return new BankFeedImportSummary(imported, duplicates, unmatched, mismatched);
    }

    @Transactional
    public BankFeedTransactionRecord manuallyMatch(
            UUID tenantId, UUID actorUserId, UUID transactionId, ManualBankReconciliationRequest request) {
        BankFeedTransactionRecord bankTransaction = transactionRepository.findByIdAndTenantId(transactionId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bank transaction not found"));
        ReportingEvent paymentEvent = reportingEventRepository
                .findByIdAndTenantIdAndEventType(request.paymentEventId(), tenantId, PAYMENT_SUCCESS)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment event not found"));
        if (!sameAmountAndCurrency(bankTransaction.getAmount(), bankTransaction.getCurrency(), paymentEvent)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Manual match requires exact amount and currency agreement");
        }
        if ("MATCHED".equals(bankTransaction.getStatus())
                && !paymentEvent.getEventId().equals(bankTransaction.getMatchedPaymentEventId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bank transaction is already matched");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        bankTransaction.setStatus("MATCHED");
        bankTransaction.setMatchedPaymentEventId(paymentEvent.getEventId());
        bankTransaction.setReconciledAt(now);
        bankTransaction.setReconciledBy(actorUserId);
        transactionRepository.save(bankTransaction);
        auditRepository.save(BankFeedAuditEvent.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .providerCode(bankTransaction.getProviderCode())
                .action("MANUAL_MATCH")
                .actorUserId(actorUserId)
                .transactionId(bankTransaction.getId())
                .reason(request.reason().trim())
                .occurredAt(now)
                .build());
        return bankTransaction;
    }

    public List<BankFeedTransactionRecord> listTransactions(UUID tenantId, String status) {
        return status == null || status.isBlank()
                ? transactionRepository.findByTenantIdOrderByOccurredAtDesc(tenantId, PageRequest.of(0, 100))
                : transactionRepository.findByTenantIdAndStatusOrderByOccurredAtDesc(
                        tenantId, status.trim().toUpperCase(Locale.ROOT), PageRequest.of(0, 100));
    }

    public List<BankFeedAuditEvent> auditHistory(UUID tenantId) {
        return auditRepository.findByTenantIdOrderByOccurredAtDesc(tenantId, PageRequest.of(0, 100));
    }

    private static boolean sameAmountAndCurrency(BigDecimal amount, String currency, ReportingEvent event) {
        return amount != null && event.getAmount() != null && amount.compareTo(event.getAmount()) == 0
                && currency != null && event.getCurrency() != null
                && currency.equalsIgnoreCase(event.getCurrency());
    }

    private static String normalizeReference(String reference) {
        if (reference == null || reference.isBlank()) return null;
        String normalized = reference.trim();
        if (normalized.length() > 128) throw new IllegalArgumentException("Bank payment reference exceeds 128 characters");
        return normalized;
    }

    private static void validate(BankFeedTransaction transaction) {
        if (transaction == null || transaction.transactionId() == null || transaction.transactionId().isBlank()
                || transaction.transactionId().trim().length() > 128
                || transaction.amount() == null || transaction.currency() == null
                || !transaction.currency().trim().matches("[A-Za-z]{3}") || transaction.occurredAt() == null) {
            throw new IllegalArgumentException("Bank feed transaction is missing valid normalized fields");
        }
    }

    private static void validateProviderCode(String providerCode) {
        if (providerCode == null || !providerCode.matches("[A-Za-z0-9._-]{1,64}")) {
            throw new IllegalArgumentException("Bank feed provider code is invalid");
        }
    }
}
