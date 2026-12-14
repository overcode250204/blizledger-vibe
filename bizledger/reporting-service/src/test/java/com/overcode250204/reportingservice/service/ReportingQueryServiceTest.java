package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.entity.ReportingEvent;
import com.overcode250204.reportingservice.exception.InvalidReportingRangeException;
import com.overcode250204.reportingservice.repository.ReportingEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportingQueryServiceTest {
    @Mock ReportingEventRepository repository;

    @Test
    void dashboardKeepsCurrenciesSeparateAndNetsRefundsFromSettledRevenue() {
        ReportingQueryService service = new ReportingQueryService(repository);
        UUID tenant = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        UUID euroOrder = UUID.randomUUID();
        UUID invoice = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).withNano(0);
        when(repository.findByTenantIdAndEventTypeInOrderByOccurredAtAscEventIdAsc(eq(tenant), anyCollection()))
                .thenReturn(List.of(
                        event("approved", tenant, "order.approved", order, null, "100.00", "USD", now.minusDays(1)),
                        event("approved-eur", tenant, "order.approved", euroOrder, null, "80.00", "EUR", now),
                        event("invoice", tenant, "invoice.created", order, invoice, "100.00", null, now.minusDays(1)),
                        event("paid", tenant, "payment.succeeded", order, invoice, null, null, now),
                        event("paid-eur", tenant, "payment.succeeded", euroOrder, UUID.randomUUID(), null, null, now),
                        event("order-paid", tenant, "order.payment_succeeded", order, null, null, null, now),
                        event("refund", tenant, "payment.refunded", null, invoice, "25.00", null, now)));

        var response = service.dashboard(tenant, LocalDate.now(ZoneOffset.UTC), LocalDate.now(ZoneOffset.UTC));

        assertEquals(2, response.revenueToday().size());
        assertEquals("EUR", response.revenueToday().getFirst().currency());
        assertEquals(0, new BigDecimal("80.00").compareTo(response.revenueToday().getFirst().amount()));
        assertEquals("USD", response.revenueToday().get(1).currency());
        assertEquals(0, new BigDecimal("75.00").compareTo(response.revenueToday().get(1).amount()));
        assertEquals(2, response.revenueTrend().size());
        assertEquals(0, new BigDecimal("80.00").compareTo(response.revenueTrend().get(0).revenue()));
        assertEquals(1, response.revenueTrend().get(0).orders());
        assertEquals(0, new BigDecimal("75.00").compareTo(response.revenueTrend().get(1).revenue()));
        assertEquals(1, response.revenueTrend().get(1).orders());
        assertEquals(0L, response.pendingApprovals());
        assertEquals(null, response.lowStockCount());
        assertEquals(List.of("lowStockCount", "activeReservations", "p95LatencyMs", "tracesLast24h"), response.unavailableMetrics());
        verify(repository).findByTenantIdAndEventTypeInOrderByOccurredAtAscEventIdAsc(eq(tenant), anyCollection());
    }

    @Test
    void reconciliationReportsMissingAndMismatchedInvoicesAndDisclosesMissingBankFeed() {
        ReportingQueryService service = new ReportingQueryService(repository);
        UUID tenant = UUID.randomUUID();
        UUID matchedOrder = UUID.randomUUID();
        UUID mismatchOrder = UUID.randomUUID();
        UUID missingOrder = UUID.randomUUID();
        UUID currencyMismatchOrder = UUID.randomUUID();
        when(repository.findByTenantIdAndEventTypeInOrderByOccurredAtAscEventIdAsc(eq(tenant), anyCollection()))
                .thenReturn(List.of(
                        event("a1", tenant, "order.approved", matchedOrder, null, "100", "USD", OffsetDateTime.now()),
                        event("a2", tenant, "order.approved", mismatchOrder, null, "50", "USD", OffsetDateTime.now()),
                        event("a3", tenant, "order.approved", missingOrder, null, "9", "VND", OffsetDateTime.now()),
                        event("a4", tenant, "order.approved", currencyMismatchOrder, null, "15", "VND", OffsetDateTime.now()),
                        event("i1", tenant, "invoice.created", matchedOrder, UUID.randomUUID(), "100", "USD", OffsetDateTime.now()),
                        event("i2", tenant, "invoice.created", mismatchOrder, UUID.randomUUID(), "49", "USD", OffsetDateTime.now()),
                        event("i3", tenant, "invoice.created", currencyMismatchOrder, UUID.randomUUID(), "15", "USD", OffsetDateTime.now())));

        var response = service.triggerReconciliation(tenant);

        assertEquals("PARTIAL", response.status());
        assertEquals("COMPLETED", response.orderInvoiceCheck());
        assertEquals("NOT_CONFIGURED", response.bankFeedStatus());
        assertEquals(4, response.approvedOrders());
        assertEquals(1, response.matchedInvoices());
        assertEquals(1, response.missingInvoices());
        assertEquals(1, response.amountMismatches());
        assertEquals(1, response.currencyMismatches());
        assertEquals(List.of("APPROVED_ORDERS_WITHOUT_INVOICE=1", "ORDER_INVOICE_AMOUNT_MISMATCH=1",
                "ORDER_INVOICE_CURRENCY_MISMATCH=1", "BANK_FEED_NOT_CONFIGURED"), response.findings());
    }

    @Test
    void rejectsInvalidDateRanges() {
        ReportingQueryService service = new ReportingQueryService(repository);
        assertThrows(InvalidReportingRangeException.class,
                () -> service.dashboard(UUID.randomUUID(), LocalDate.now(), LocalDate.now().minusDays(1)));
    }

    private static ReportingEvent event(String id, UUID tenant, String type, UUID orderId, UUID invoiceId,
                                        String amount, String currency, OffsetDateTime occurredAt) {
        return ReportingEvent.builder().eventId(id).tenantId(tenant).eventType(type).orderId(orderId)
                .invoiceId(invoiceId).amount(amount == null ? null : new BigDecimal(amount))
                .currency(currency).occurredAt(occurredAt).build();
    }
}
