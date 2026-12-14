package com.overcode250204.inventoryservice.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.event.EventEnvelope;
import com.overcode250204.inventoryservice.service.IInventoryService;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OrderEventConsumerTest {

    @Test
    void orderCancelledEventRequestsTenantScopedStockRelease() throws Exception {
        IInventoryService inventoryService = mock(IInventoryService.class);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        OrderEventConsumer consumer = new OrderEventConsumer(inventoryService, mapper);
        UUID tenantId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        String message = mapper.writeValueAsString(EventEnvelope.of(
                "order.cancelled", "order-service", "trace-1", tenantId.toString(),
                Map.of("orderId", orderId.toString(), "tenantId", tenantId.toString())));

        consumer.consumeOrderEvents(message);

        verify(inventoryService).releaseStock(tenantId, orderId, "trace-1");
    }
}
