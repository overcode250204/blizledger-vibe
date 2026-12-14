package com.overcode250204.reportingservice.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.annotation.IdempotentInbox;
import com.overcode250204.common.event.EventEnvelope;
import com.overcode250204.reportingservice.entity.ReportingEvent;
import com.overcode250204.reportingservice.service.ReportingEventService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class ReportingEventConsumer {
    private static final Set<String> SUPPORTED_EVENTS = Set.of(
            "order.approval_requested", "order.manager_approved", "order.approved",
            "order.payment_succeeded", "order.cancelled", "invoice.created",
            "payment.succeeded", "payment.refunded");

    private final ObjectMapper objectMapper;
    private final ReportingEventService eventService;

    @KafkaListener(topics = "order.events", groupId = "reporting-group")
    @IdempotentInbox(eventIdSpel = "#p0", eventType = "order.events")
    public void consumeOrderEvent(String rawEvent) {
        consume(rawEvent);
    }

    @KafkaListener(topics = "payment.events", groupId = "reporting-group")
    @IdempotentInbox(eventIdSpel = "#p0", eventType = "payment.events")
    public void consumePaymentEvent(String rawEvent) {
        consume(rawEvent);
    }

    private void consume(String rawEvent) {
        try {
            EventEnvelope envelope = objectMapper.readValue(rawEvent, EventEnvelope.class);
            if (envelope.eventId() == null || envelope.eventType() == null || envelope.tenantId() == null
                    || envelope.occurredAt() == null) {
                throw new IllegalArgumentException("Event envelope is missing required fields");
            }
            if (!SUPPORTED_EVENTS.contains(envelope.eventType())) {
                log.debug("Ignoring unsupported reporting event type={}", envelope.eventType());
                return;
            }
            if (envelope.traceId() == null || envelope.traceId().isBlank()) MDC.remove("traceId");
            else MDC.put("traceId", envelope.traceId());
            MDC.put("tenantId", envelope.tenantId());
            Map<String, Object> data = envelope.data() == null ? Map.of() : envelope.data();
            UUID orderId = uuid(first(data, "orderId"));
            UUID invoiceId = uuid(first(data, "invoiceId"));
            String referenceNo = text(data.get("referenceNo"));
            BigDecimal amount = decimal(data.get("totalAmount"));
            if (amount == null) amount = decimal(data.get("amount"));
            String currency = text(data.get("currency"));

            if ("order.approved".equals(envelope.eventType()) && (orderId == null || amount == null || currency == null)) {
                throw new IllegalArgumentException("order.approved event requires orderId, totalAmount and currency");
            }
            if ("invoice.created".equals(envelope.eventType()) && (orderId == null || invoiceId == null || amount == null)) {
                throw new IllegalArgumentException("invoice.created event requires orderId, invoiceId and amount");
            }
            if ("payment.succeeded".equals(envelope.eventType()) && (orderId == null || invoiceId == null)) {
                throw new IllegalArgumentException("payment.succeeded event requires orderId and invoiceId");
            }
            if ("payment.refunded".equals(envelope.eventType()) && (invoiceId == null || amount == null)) {
                throw new IllegalArgumentException("payment.refunded event requires invoiceId and amount");
            }

            eventService.record(ReportingEvent.builder()
                    .eventId(envelope.eventId())
                    .tenantId(UUID.fromString(envelope.tenantId()))
                    .eventType(envelope.eventType())
                    .orderId(orderId)
                    .invoiceId(invoiceId)
                    .referenceNo(referenceNo)
                    .amount(amount)
                    .currency(currency)
                    .occurredAt(envelope.occurredAt())
                    .build());
        } catch (Exception exception) {
            log.error("Reporting event projection failed", exception);
            throw new IllegalStateException("Reporting event projection failed", exception);
        } finally {
            MDC.remove("traceId");
            MDC.remove("tenantId");
        }
    }

    private static Object first(Map<String, Object> data, String key) { return data.get(key); }
    private static UUID uuid(Object value) { return value == null ? null : UUID.fromString(value.toString()); }
    private static String text(Object value) { return value == null ? null : value.toString(); }
    private static BigDecimal decimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal decimal) return decimal;
        return new BigDecimal(value.toString());
    }
}
