package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.bankfeed.BankFeedPage;
import com.overcode250204.reportingservice.bankfeed.BankFeedProvider;
import com.overcode250204.reportingservice.dto.BankFeedStatusResponse;
import com.overcode250204.reportingservice.dto.BankFeedImportSummary;
import com.overcode250204.reportingservice.dto.BankFeedSyncResponse;
import com.overcode250204.reportingservice.entity.BankFeedAuditEvent;
import com.overcode250204.reportingservice.entity.BankFeedTransactionRecord;
import com.overcode250204.reportingservice.repository.BankFeedTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BankFeedService {
    private final ObjectProvider<BankFeedProvider> provider;
    private final BankFeedImportService importService;
    private final BankFeedTransactionRepository transactionRepository;

    public BankFeedStatusResponse status(UUID tenantId) {
        BankFeedProvider configured = provider.getIfAvailable();
        return new BankFeedStatusResponse(
                configured == null ? "NOT_CONFIGURED" : "READY",
                configured != null,
                configured == null ? null : configured.providerCode(),
                transactionRepository.countByTenantIdAndStatus(tenantId, "MATCHED"),
                transactionRepository.countByTenantIdAndStatus(tenantId, "UNMATCHED"),
                transactionRepository.countByTenantIdAndStatus(tenantId, "MISMATCH"));
    }

    public BankFeedSyncResponse sync(UUID tenantId, UUID actorUserId, OffsetDateTime fromInclusive, String cursor) {
        BankFeedProvider configured = provider.getIfAvailable();
        if (configured == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Bank feed is not configured. Add a provider adapter and tenant-scoped credentials before syncing.");
        }
        OffsetDateTime from = fromInclusive == null ? OffsetDateTime.now(ZoneOffset.UTC).minusDays(7) : fromInclusive;
        BankFeedPage page = configured.fetch(tenantId, from, cursor);
        BankFeedImportSummary imported = importService.importPage(
                tenantId, actorUserId, configured.providerCode(), page.transactions(), page.nextCursor());
        return new BankFeedSyncResponse(
                page.nextCursor() == null ? "IMPORTED" : "IMPORTED_MORE",
                configured.providerCode(), page.transactions().size(), imported.importedCount(),
                imported.duplicateCount(), imported.unmatchedCount(), imported.mismatchCount(),
                page.nextCursor(), from);
    }

    public List<BankFeedTransactionRecord> transactions(UUID tenantId, String status) {
        return importService.listTransactions(tenantId, status);
    }

    public List<BankFeedAuditEvent> auditHistory(UUID tenantId) {
        return importService.auditHistory(tenantId);
    }

    public BankFeedTransactionRecord manuallyMatch(
            UUID tenantId, UUID actorUserId, UUID transactionId,
            com.overcode250204.reportingservice.dto.ManualBankReconciliationRequest request) {
        return importService.manuallyMatch(tenantId, actorUserId, transactionId, request);
    }
}
