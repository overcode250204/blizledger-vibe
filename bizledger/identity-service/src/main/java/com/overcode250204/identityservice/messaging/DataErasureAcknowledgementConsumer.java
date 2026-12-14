package com.overcode250204.identityservice.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.identityservice.entity.DataErasureRequest;
import com.overcode250204.identityservice.repository.DataErasureRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataErasureAcknowledgementConsumer {
    private static final String ACK_EVENT_TYPE = "compliance.data-erasure.service-processed";
    private static final String SERVICE_NAME = "notifications";
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

    private final ObjectMapper objectMapper;
    private final DataErasureRequestRepository requestRepository;

    @KafkaListener(
            topics = "compliance.events",
            groupId = "identity-compliance-erasure-ack",
            properties = "auto.offset.reset=earliest")
    @Transactional
    public void onMessage(String payload) {
        JsonNode envelope;
        try {
            envelope = objectMapper.readTree(payload);
        } catch (JsonProcessingException malformedJson) {
            throw new IllegalArgumentException("Compliance event is not valid JSON", malformedJson);
        }

        if (!ACK_EVENT_TYPE.equals(text(envelope, "eventType"))) {
            return;
        }
        if (!"notification-service".equals(text(envelope, "source"))) {
            log.warn("Ignoring data-erasure acknowledgement from unexpected source {}", text(envelope, "source"));
            return;
        }

        JsonNode data = envelope.path("data");
        if (!SERVICE_NAME.equals(text(data, "service"))) {
            log.warn("Ignoring unsupported data-erasure service acknowledgement for service {}", text(data, "service"));
            return;
        }

        UUID tenantId = uuid(envelope, "tenantId");
        UUID requestId = uuid(data, "requestId");
        UUID subjectId = uuid(data, "subjectId");
        DataErasureRequest request = requestRepository.findByIdAndTenantId(requestId, tenantId).orElse(null);
        if (request == null) {
            log.warn("Ignoring acknowledgement for missing or cross-tenant erasure request {}", requestId);
            return;
        }
        if (!request.getSubjectId().equals(subjectId)) {
            log.warn("Ignoring acknowledgement with a subject mismatch for erasure request {}", requestId);
            return;
        }

        try {
            List<String> processed = new ArrayList<>(objectMapper.readValue(request.getProcessedServices(), STRING_LIST));
            if (processed.contains(SERVICE_NAME)) {
                return;
            }
            List<String> pending = new ArrayList<>(objectMapper.readValue(request.getPendingServices(), STRING_LIST));
            if (!pending.remove(SERVICE_NAME)) {
                log.warn("Erasure request {} did not list notifications as pending; acknowledgement ignored", requestId);
                return;
            }

            processed.add(SERVICE_NAME);
            request.setProcessedServices(objectMapper.writeValueAsString(processed));
            request.setPendingServices(objectMapper.writeValueAsString(pending));
            request.setStatus(pending.isEmpty() ? "COMPLETE" : "PARTIAL");
            request.setReason(pending.isEmpty()
                    ? "All configured service acknowledgements were received. Retained financial records remain subject to the approved tenant retention policy."
                    : "Identity and notifications have been processed. Other services remain pending; retained financial records require an approved tenant retention policy.");
            requestRepository.save(request);
        } catch (IOException invalidStoredLists) {
            throw new IllegalStateException("Stored erasure request contains invalid service lists", invalidStoredLists);
        }
    }

    private static String text(JsonNode node, String property) {
        JsonNode value = node.path(property);
        return value.isTextual() ? value.asText() : null;
    }

    private static UUID uuid(JsonNode node, String property) {
        String value = text(node, property);
        try {
            UUID parsed = UUID.fromString(value == null ? "" : value);
            if (parsed.equals(new UUID(0, 0))) {
                throw new IllegalArgumentException(property + " must not be empty");
            }
            return parsed;
        } catch (IllegalArgumentException invalidId) {
            throw new IllegalArgumentException("Compliance event has an invalid " + property, invalidId);
        }
    }
}
