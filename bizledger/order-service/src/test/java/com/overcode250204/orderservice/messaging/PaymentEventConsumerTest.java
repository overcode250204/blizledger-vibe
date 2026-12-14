package com.overcode250204.orderservice.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.event.EventEnvelope;
import com.overcode250204.orderservice.service.IOrderService;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class PaymentEventConsumerTest {

    @Test
    void paymentFailedEventRequestsOrderFailureTransition() throws Exception {
        IOrderService orderService = mock(IOrderService.class);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        PaymentEventConsumer consumer = new PaymentEventConsumer(orderService, mapper);
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String message = mapper.writeValueAsString(EventEnvelope.of(
                "payment.failed", "payment-service", "trace-2", tenantId.toString(),
                Map.of("orderId", orderId.toString(), "reason", "PAYMENT_DECLINED")));

        consumer.consumePaymentEvents(message);

        verify(orderService).handlePaymentFailed(tenantId, orderId, "PAYMENT_DECLINED");
    }
}
