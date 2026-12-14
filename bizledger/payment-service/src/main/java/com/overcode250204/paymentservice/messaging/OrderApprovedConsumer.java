package com.overcode250204.paymentservice.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.annotation.IdempotentInbox;
import com.overcode250204.common.event.EventEnvelope;
import com.overcode250204.paymentservice.service.IPaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * OrderApprovedConsumer — listens to order-service approved events.
 * ─────────────────────────────────────────────────────────────────
 * Installs invoices downstream. Secured with @IdempotentInbox.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OrderApprovedConsumer {

    private final IPaymentService paymentService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "order.events", groupId = "payment-group")
    @IdempotentInbox(eventIdSpel = "#p0", eventType = "order.events")
    public void consumeOrderApproved(String message) {
        log.info("[Kafka Consumer] Received order event: {}", message);

        try {
            EventEnvelope envelope = objectMapper.readValue(message, EventEnvelope.class);

            MDC.put("traceId", envelope.traceId());
            MDC.put("tenantId", envelope.tenantId());

            UUID tenantId = UUID.fromString(envelope.tenantId());
            Map<String, Object> data = envelope.data();

            switch (envelope.eventType()) {
                case "order.approved" -> {
                    UUID orderId = UUID.fromString((String) data.get("orderId"));
                    BigDecimal amount = decimal(data.get("totalAmount"));
                    if (amount == null) {
                        throw new IllegalArgumentException("order.approved event requires totalAmount");
                    }
                    String currency = (String) data.get("currency");
                    paymentService.createInvoice(tenantId, orderId, amount, currency, envelope.traceId());
                }
                case "order.cancelled" -> paymentService.handleOrderCancelled(
                        tenantId, UUID.fromString((String) data.get("orderId")));
                case "order.payment_refund_requested" -> paymentService.refundPaymentForOrder(
                        tenantId, UUID.fromString((String) data.get("orderId")));
                default -> log.debug("Ignored order event: {}", envelope.eventType());
            }

        } catch (Exception e) {
            log.error("Failed to parse and resolve order approvals", e);
            throw new IllegalStateException("Failed to process order approval event", e);
        } finally {
            MDC.clear();
        }
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal decimal) return decimal;
        if (value instanceof Number || value instanceof CharSequence) {
            return new BigDecimal(value.toString());
        }
        throw new IllegalArgumentException("Event amount must be numeric");
    }
}
