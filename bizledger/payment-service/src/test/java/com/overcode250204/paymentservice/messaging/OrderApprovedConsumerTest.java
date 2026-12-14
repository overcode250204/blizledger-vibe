package com.overcode250204.paymentservice.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.event.EventEnvelope;
import com.overcode250204.paymentservice.service.IPaymentService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OrderApprovedConsumerTest {

    @Test
    void orderApprovedEventPreservesDecimalStringWhenCreatingInvoice() throws Exception {
        IPaymentService paymentService = mock(IPaymentService.class);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        OrderApprovedConsumer consumer = new OrderApprovedConsumer(paymentService, mapper);
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String message = mapper.writeValueAsString(EventEnvelope.of(
                "order.approved", "order-service", "trace-order", tenantId.toString(),
                Map.of("orderId", orderId.toString(), "totalAmount", "123456789012345.1234", "currency", "VND")));

        consumer.consumeOrderApproved(message);

        verify(paymentService).createInvoice(eq(tenantId), eq(orderId),
                eq(new BigDecimal("123456789012345.1234")), eq("VND"), eq("trace-order"));
    }

    @Test
    void orderCancelledEventRequestsPendingInvoiceCancellation() throws Exception {
        IPaymentService paymentService = mock(IPaymentService.class);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        OrderApprovedConsumer consumer = new OrderApprovedConsumer(paymentService, mapper);
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String message = mapper.writeValueAsString(EventEnvelope.of(
                "order.cancelled", "order-service", "trace-3", tenantId.toString(),
                Map.of("orderId", orderId.toString(), "tenantId", tenantId.toString())));

        consumer.consumeOrderApproved(message);

        verify(paymentService).handleOrderCancelled(tenantId, orderId);
    }

    @Test
    void latePaymentRefundRequestRoutesToPaymentCompensation() throws Exception {
        IPaymentService paymentService = mock(IPaymentService.class);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        OrderApprovedConsumer consumer = new OrderApprovedConsumer(paymentService, mapper);
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String message = mapper.writeValueAsString(EventEnvelope.of(
                "order.payment_refund_requested", "order-service", "trace-late", tenantId.toString(),
                Map.of("orderId", orderId.toString(), "tenantId", tenantId.toString())));

        consumer.consumeOrderApproved(message);

        verify(paymentService).refundPaymentForOrder(tenantId, orderId);
    }
}
