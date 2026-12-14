package com.overcode250204.reportingservice.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ReconciliationResponse(
        UUID jobId,
        String status,
        String correlationId,
        String orderInvoiceCheck,
        String bankFeedStatus,
        long approvedOrders,
        long matchedInvoices,
        long missingInvoices,
        long amountMismatches,
        long currencyMismatches,
        long bankTransactions,
        long matchedBankTransactions,
        long unmatchedBankTransactions,
        long bankMismatches,
        @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime completedAt,
        List<String> findings) {
}
