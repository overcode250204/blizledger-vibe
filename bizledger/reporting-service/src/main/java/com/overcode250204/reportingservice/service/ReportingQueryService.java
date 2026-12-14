package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.dto.CurrencyAmount;
import com.overcode250204.reportingservice.dto.DashboardResponse;
import com.overcode250204.reportingservice.dto.OrderStatusCount;
import com.overcode250204.reportingservice.dto.ReconciliationResponse;
import com.overcode250204.reportingservice.dto.RevenueTrendPoint;
import com.overcode250204.reportingservice.entity.ReportingEvent;
import com.overcode250204.reportingservice.exception.InvalidReportingRangeException;
import com.overcode250204.reportingservice.dto.BankFeedStatusResponse;
import com.overcode250204.reportingservice.repository.ReportingEventRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReportingQueryService {
    private static final List<String> ORDER_AND_PAYMENT_EVENTS = List.of(
            "order.approval_requested", "order.manager_approved", "order.approved",
            "order.payment_succeeded", "order.cancelled", "invoice.created",
            "payment.succeeded", "payment.refunded");
    private static final List<String> ORDER_STATE_EVENTS = List.of(
            "order.approval_requested", "order.manager_approved", "order.approved",
            "order.payment_succeeded", "order.cancelled", "payment.succeeded");
    private static final List<String> UNAVAILABLE_METRICS = List.of(
            "lowStockCount", "activeReservations", "p95LatencyMs", "tracesLast24h");

    private final ReportingEventRepository eventRepository;
    private final BankFeedService bankFeedService;

    @Transactional(readOnly = true)
    public DashboardResponse dashboard(UUID tenantId, LocalDate requestedFrom, LocalDate requestedTo) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate to = requestedTo == null ? today : requestedTo;
        LocalDate from = requestedFrom == null ? to.minusDays(13) : requestedFrom;
        validateRange(from, to);

        List<ReportingEvent> events = eventRepository
                .findByTenantIdAndEventTypeInOrderByOccurredAtAscEventIdAsc(tenantId, ORDER_AND_PAYMENT_EVENTS);
        Map<UUID, ReportingEvent> currentOrderStates = latestOrderStates(events);
        Map<UUID, ReportingEvent> approvedOrders = latestApprovedOrderEvents(events);
        Map<UUID, ReportingEvent> invoices = latestInvoiceEvents(events);

        Map<String, Long> statusCounts = new java.util.TreeMap<>();
        currentOrderStates.values().forEach(event -> statusCounts.merge(statusOf(event.getEventType()), 1L, Long::sum));
        List<OrderStatusCount> ordersByStatus = statusCounts.entrySet().stream()
                .map(entry -> new OrderStatusCount(entry.getKey(), entry.getValue())).toList();

        Map<UUID, OffsetDateTime> paidAtByOrder = paidAtByOrder(events);
        Map<DailyCurrency, RevenueAccumulator> revenue = new HashMap<>();
        Map<String, BigDecimal> todayRevenue = new HashMap<>();
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        for (Map.Entry<UUID, OffsetDateTime> paid : paidAtByOrder.entrySet()) {
            ReportingEvent order = approvedOrders.get(paid.getKey());
            if (order == null || order.getAmount() == null || order.getCurrency() == null) {
                continue;
            }
            LocalDate paidDate = paid.getValue().atZoneSameInstant(ZoneOffset.UTC).toLocalDate();
            if (!paidDate.isBefore(from) && !paidDate.isAfter(to)) {
                revenue.computeIfAbsent(new DailyCurrency(paidDate, order.getCurrency()), ignored -> new RevenueAccumulator())
                        .add(order.getAmount(), 1);
            }
            if (paidDate.equals(todayUtc)) {
                todayRevenue.merge(order.getCurrency(), order.getAmount(), BigDecimal::add);
            }
        }

        Map<UUID, UUID> invoiceToOrder = new HashMap<>();
        invoices.values().forEach(invoice -> {
            if (invoice.getInvoiceId() != null && invoice.getOrderId() != null) {
                invoiceToOrder.put(invoice.getInvoiceId(), invoice.getOrderId());
            }
        });
        for (ReportingEvent event : events) {
            if (!"payment.refunded".equals(event.getEventType()) || event.getAmount() == null || event.getInvoiceId() == null) {
                continue;
            }
            UUID orderId = invoiceToOrder.get(event.getInvoiceId());
            ReportingEvent order = orderId == null ? null : approvedOrders.get(orderId);
            if (order == null || order.getCurrency() == null) {
                continue;
            }
            LocalDate refundedDate = event.getOccurredAt().atZoneSameInstant(ZoneOffset.UTC).toLocalDate();
            if (!refundedDate.isBefore(from) && !refundedDate.isAfter(to)) {
                revenue.computeIfAbsent(new DailyCurrency(refundedDate, order.getCurrency()), ignored -> new RevenueAccumulator())
                        .add(event.getAmount().negate(), 0);
            }
            if (refundedDate.equals(todayUtc)) {
                todayRevenue.merge(order.getCurrency(), event.getAmount().negate(), BigDecimal::add);
            }
        }

        List<RevenueTrendPoint> trend = revenue.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(DailyCurrency::date).thenComparing(DailyCurrency::currency)))
                .map(entry -> new RevenueTrendPoint(entry.getKey().date(), entry.getKey().currency(),
                        entry.getValue().amount(), entry.getValue().orders())).toList();
        List<CurrencyAmount> todayByCurrency = todayRevenue.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(entry -> new CurrencyAmount(entry.getKey(), entry.getValue())).toList();
        OffsetDateTime dataAsOf = events.stream().map(ReportingEvent::getOccurredAt)
                .max(Comparator.naturalOrder()).orElse(null);

        return new DashboardResponse(todayByCurrency, trend, ordersByStatus, null,
                statusCounts.getOrDefault("PENDING_APPROVAL", 0L), null, null, null,
                from, to, dataAsOf, UNAVAILABLE_METRICS);
    }

    @Transactional(readOnly = true)
    public ReconciliationResponse triggerReconciliation(UUID tenantId) {
        List<ReportingEvent> events = eventRepository
                .findByTenantIdAndEventTypeInOrderByOccurredAtAscEventIdAsc(tenantId, ORDER_AND_PAYMENT_EVENTS);
        Map<UUID, ReportingEvent> approved = latestApprovedOrderEvents(events);
        Map<UUID, List<ReportingEvent>> invoicesByOrder = new HashMap<>();
        for (ReportingEvent event : events) {
            if ("invoice.created".equals(event.getEventType()) && event.getOrderId() != null) {
                invoicesByOrder.computeIfAbsent(event.getOrderId(), ignored -> new ArrayList<>()).add(event);
            }
        }

        long missingInvoices = 0;
        long amountMismatches = 0;
        long currencyMismatches = 0;
        long matchedInvoices = 0;
        for (Map.Entry<UUID, ReportingEvent> entry : approved.entrySet()) {
            List<ReportingEvent> invoiceEvents = invoicesByOrder.getOrDefault(entry.getKey(), List.of());
            if (invoiceEvents.isEmpty()) {
                missingInvoices++;
                continue;
            }
            BigDecimal orderAmount = entry.getValue().getAmount();
            String orderCurrency = entry.getValue().getCurrency();
            boolean amountMatches = orderAmount != null && invoiceEvents.stream()
                    .anyMatch(invoice -> invoice.getAmount() != null
                            && orderAmount.compareTo(invoice.getAmount()) == 0);
            boolean currencyMatches = amountMatches && orderCurrency != null && invoiceEvents.stream()
                    .anyMatch(invoice -> invoice.getAmount() != null
                            && orderAmount.compareTo(invoice.getAmount()) == 0
                            && orderCurrency.equalsIgnoreCase(invoice.getCurrency()));
            if (currencyMatches) {
                matchedInvoices++;
            } else if (amountMatches) {
                currencyMismatches++;
            } else {
                amountMismatches++;
            }
        }

        List<String> findings = new ArrayList<>();
        if (missingInvoices > 0) findings.add("APPROVED_ORDERS_WITHOUT_INVOICE=" + missingInvoices);
        if (amountMismatches > 0) findings.add("ORDER_INVOICE_AMOUNT_MISMATCH=" + amountMismatches);
        if (currencyMismatches > 0) findings.add("ORDER_INVOICE_CURRENCY_MISMATCH=" + currencyMismatches);
        BankFeedStatusResponse bank = bankFeedService.status(tenantId);
        long bankTransactions = bank.matchedCount() + bank.unmatchedCount() + bank.mismatchCount();
        if (!bank.configured()) findings.add("BANK_FEED_NOT_CONFIGURED");
        if (bank.unmatchedCount() > 0) findings.add("UNMATCHED_BANK_TRANSACTIONS=" + bank.unmatchedCount());
        if (bank.mismatchCount() > 0) findings.add("BANK_PAYMENT_MISMATCHES=" + bank.mismatchCount());
        String status = !bank.configured() || bank.unmatchedCount() > 0 || bank.mismatchCount() > 0
                || missingInvoices > 0 || amountMismatches > 0 || currencyMismatches > 0
                ? "PARTIAL" : "COMPLETED";
        return new ReconciliationResponse(UUID.randomUUID(), status, correlationId(),
                "COMPLETED", bank.status(), approved.size(), matchedInvoices, missingInvoices,
                amountMismatches, currencyMismatches, bankTransactions, bank.matchedCount(),
                bank.unmatchedCount(), bank.mismatchCount(), OffsetDateTime.now(ZoneOffset.UTC), List.copyOf(findings));
    }

    @Transactional(readOnly = true)
    public List<RevenueTrendPoint> revenueRows(UUID tenantId, LocalDate from, LocalDate to) {
        return dashboard(tenantId, from, to).revenueTrend();
    }

    private static Map<UUID, ReportingEvent> latestOrderStates(List<ReportingEvent> events) {
        Map<UUID, ReportingEvent> result = new HashMap<>();
        for (ReportingEvent event : events) {
            if (!ORDER_STATE_EVENTS.contains(event.getEventType()) || event.getOrderId() == null) continue;
            ReportingEvent previous = result.get(event.getOrderId());
            if (isNewer(event, previous)) result.put(event.getOrderId(), event);
        }
        return result;
    }

    private static Map<UUID, ReportingEvent> latestApprovedOrderEvents(List<ReportingEvent> events) {
        Map<UUID, ReportingEvent> result = new HashMap<>();
        for (ReportingEvent event : events) {
            if (!"order.approved".equals(event.getEventType()) || event.getOrderId() == null) continue;
            ReportingEvent previous = result.get(event.getOrderId());
            if (isNewer(event, previous)) result.put(event.getOrderId(), event);
        }
        return result;
    }

    private static Map<UUID, ReportingEvent> latestInvoiceEvents(List<ReportingEvent> events) {
        Map<UUID, ReportingEvent> result = new HashMap<>();
        for (ReportingEvent event : events) {
            if (!"invoice.created".equals(event.getEventType()) || event.getInvoiceId() == null) continue;
            ReportingEvent previous = result.get(event.getInvoiceId());
            if (isNewer(event, previous)) result.put(event.getInvoiceId(), event);
        }
        return result;
    }

    private static Map<UUID, OffsetDateTime> paidAtByOrder(List<ReportingEvent> events) {
        Map<UUID, OffsetDateTime> result = new HashMap<>();
        for (ReportingEvent event : events) {
            if (!("order.payment_succeeded".equals(event.getEventType()) || "payment.succeeded".equals(event.getEventType()))
                    || event.getOrderId() == null) continue;
            result.merge(event.getOrderId(), event.getOccurredAt(),
                    (left, right) -> left.isBefore(right) ? left : right);
        }
        return result;
    }

    private static boolean isNewer(ReportingEvent candidate, ReportingEvent previous) {
        return previous == null || candidate.getOccurredAt().isAfter(previous.getOccurredAt())
                || (candidate.getOccurredAt().isEqual(previous.getOccurredAt())
                && candidate.getEventId().compareTo(previous.getEventId()) > 0);
    }

    private static String statusOf(String eventType) {
        return switch (eventType) {
            case "order.approval_requested" -> "PENDING_APPROVAL";
            case "order.manager_approved", "order.approved" -> "APPROVED";
            case "order.payment_succeeded", "payment.succeeded" -> "PAID";
            case "order.cancelled" -> "CANCELLED";
            default -> "UNKNOWN";
        };
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) throw new InvalidReportingRangeException("from must be on or before to");
        if (from.plusDays(365).isBefore(to)) throw new InvalidReportingRangeException("date range cannot exceed 366 days");
    }

    private static String correlationId() {
        String traceId = MDC.get("traceId");
        return traceId == null || traceId.isBlank() ? UUID.randomUUID().toString() : traceId;
    }

    private record DailyCurrency(LocalDate date, String currency) { }

    private static final class RevenueAccumulator {
        private BigDecimal amount = BigDecimal.ZERO;
        private long orders;

        void add(BigDecimal value, long orderCount) {
            amount = amount.add(value);
            orders += orderCount;
        }

        BigDecimal amount() { return amount; }
        long orders() { return orders; }
    }
}
