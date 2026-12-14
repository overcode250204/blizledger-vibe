package com.overcode250204.common.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;

public final class InboxEventIdResolver {
    private final ObjectMapper objectMapper;

    public InboxEventIdResolver(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String resolve(Object payload) {
        try {
            Object candidate;
            if (payload instanceof String json) {
                JsonNode envelope = objectMapper.readTree(json);
                candidate = envelope == null ? null : envelope.path("eventId").isMissingNode()
                        ? null : envelope.path("eventId").asText();
            } else if (payload instanceof JsonNode envelope) {
                candidate = envelope.path("eventId").isMissingNode() ? null : envelope.path("eventId").asText();
            } else if (payload instanceof Map<?, ?> envelope) {
                candidate = envelope.get("eventId");
            } else {
                candidate = null;
            }
            if (!(candidate instanceof String eventId) || eventId.isBlank()) {
                throw new IllegalArgumentException("Kafka event envelope is missing a non-empty eventId");
            }
            return eventId;
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Kafka event payload is not valid JSON", exception);
        }
    }
}
