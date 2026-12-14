package com.overcode250204.common.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InboxEventIdResolverTest {
    private final InboxEventIdResolver resolver = new InboxEventIdResolver(new ObjectMapper());

    @Test
    void extractsEventIdFromStringKafkaEnvelope() {
        assertEquals("evt-123", resolver.resolve("""
                {"eventId":"evt-123","eventType":"order.created","data":{}}
                """));
    }

    @Test
    void extractsEventIdFromEnvelopeObject() {
        assertEquals("evt-456", resolver.resolve(Map.of("eventId", "evt-456")));
    }

    @Test
    void rejectsMalformedOrMissingEventId() {
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve("not-json"));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve("{\"eventType\":\"order.created\"}"));
    }
}
