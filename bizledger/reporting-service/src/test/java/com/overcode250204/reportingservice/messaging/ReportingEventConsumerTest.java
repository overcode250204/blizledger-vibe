package com.overcode250204.reportingservice.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.event.EventEnvelope;
import com.overcode250204.reportingservice.entity.ReportingEvent;
import com.overcode250204.reportingservice.service.ReportingEventService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ReportingEventConsumerTest {
    @Test
    void projectsInvoiceAmountCurrencyAndOrderIdentityFromPaymentEvent() throws Exception {
        ReportingEventService eventService = mock(ReportingEventService.class);
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        ReportingEventConsumer consumer = new ReportingEventConsumer(objectMapper, eventService);
        UUID tenant = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        UUID invoice = UUID.randomUUID();
        EventEnvelope envelope = new EventEnvelope("invoice-event-1", "invoice.created", 1,
                OffsetDateTime.parse("2026-11-10T10:15:30Z"), "payment-service", "trace-2", tenant.toString(),
                Map.of("orderId", order.toString(), "invoiceId", invoice.toString(),
                        "amount", "123456789012345.1234", "currency", "VND"));

        consumer.consumePaymentEvent(objectMapper.writeValueAsString(envelope));

        ArgumentCaptor<ReportingEvent> event = ArgumentCaptor.forClass(ReportingEvent.class);
        verify(eventService).record(event.capture());
        assertEquals(order, event.getValue().getOrderId());
        assertEquals(invoice, event.getValue().getInvoiceId());
        assertEquals("123456789012345.1234", event.getValue().getAmount().toPlainString());
        assertEquals("VND", event.getValue().getCurrency());
    }

    @Test
    void projectsOrderApprovalEnvelopeWithoutQueryingTheOrderDatabase() throws Exception {
        ReportingEventService eventService = mock(ReportingEventService.class);
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        ReportingEventConsumer consumer = new ReportingEventConsumer(objectMapper, eventService);
        UUID tenant = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        OffsetDateTime occurredAt = OffsetDateTime.parse("2026-11-10T10:15:30Z");
        EventEnvelope envelope = new EventEnvelope("evt-42", "order.approved", 1, occurredAt,
                "order-service", "trace-1", tenant.toString(),
                Map.of("orderId", order.toString(), "totalAmount", 90.5, "currency", "EUR"));

        consumer.consumeOrderEvent(objectMapper.writeValueAsString(envelope));

        ArgumentCaptor<ReportingEvent> event = ArgumentCaptor.forClass(ReportingEvent.class);
        verify(eventService).record(event.capture());
        assertEquals("evt-42", event.getValue().getEventId());
        assertEquals(tenant, event.getValue().getTenantId());
        assertEquals(order, event.getValue().getOrderId());
        assertEquals("90.5", event.getValue().getAmount().toPlainString());
        assertEquals("EUR", event.getValue().getCurrency());
    }
}
