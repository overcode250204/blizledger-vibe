package com.overcode250204.common.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.common.event.EventEnvelope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@RestController
@RequestMapping("/api/v1/messaging/dead-letters")
@RequiredArgsConstructor
@Slf4j
public class KafkaDeadLetterReplayController {
    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(2);

    private final ConsumerFactory<String, String> consumerFactory;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbcTemplate;

    @Value("${bizledger.messaging.recovery.dead-letter-topic-prefix}")
    private String deadLetterTopicPrefix;

    @Value("${bizledger.messaging.recovery.source-topics}")
    private List<String> sourceTopics;

    @PostMapping("/{sourceTopic}/{partition}/{offset}/replay")
    @PreAuthorize("hasAuthority('messaging:replay') and hasAnyRole('OWNER', 'ADMIN')")
    public DeadLetterReplayResponse replay(
            @PathVariable String sourceTopic,
            @PathVariable int partition,
            @PathVariable long offset,
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader("X-User-Id") UUID actorId) {
        if (partition < 0 || offset < 0 || !sourceTopics.contains(sourceTopic)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dead-letter record not found");
        }

        String deadLetterTopic = deadLetterTopicPrefix + sourceTopic;
        TopicPartition topicPartition = new TopicPartition(deadLetterTopic, partition);
        ConsumerRecord<String, String> deadLetter = readRecord(topicPartition, offset);
        EventEnvelope envelope = parseEnvelope(deadLetter.value());
        if (envelope.tenantId() == null || !tenantId.toString().equals(envelope.tenantId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dead-letter record not found");
        }

        UUID replayId = UUID.randomUUID();
        OffsetDateTime requestedAt = OffsetDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO dead_letter_replay_audit
                            (id, tenant_id, actor_id, source_topic, dead_letter_partition,
                             dead_letter_offset, event_id, status, requested_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'REQUESTED', ?)
                        """,
                replayId, tenantId, actorId, sourceTopic, partition, offset, envelope.eventId(), requestedAt);
        SendResult<String, String> published;
        try {
            published = kafkaTemplate.send(
                    new ProducerRecord<>(sourceTopic, deadLetter.key(), deadLetter.value()))
                    .get(10, TimeUnit.SECONDS);
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            String failureStatus = exception instanceof TimeoutException ? "UNKNOWN" : "FAILED";
            jdbcTemplate.update("""
                            UPDATE dead_letter_replay_audit
                            SET status = ?, completed_at = ?, failure_type = ?
                            WHERE id = ? AND tenant_id = ?
                            """,
                    failureStatus, OffsetDateTime.now(), exception.getClass().getSimpleName(), replayId, tenantId);
            log.error("Kafka dead-letter replay failed serviceTopic={} eventId={} tenantId={} actorId={} dltPartition={} dltOffset={} failureType={}",
                    sourceTopic, envelope.eventId(), tenantId, actorId, partition, offset,
                    exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dead-letter replay could not be confirmed", exception);
        }

        var metadata = published.getRecordMetadata();
        try {
            jdbcTemplate.update("""
                            UPDATE dead_letter_replay_audit
                            SET status = 'REPLAYED', completed_at = ?, published_partition = ?, published_offset = ?
                            WHERE id = ? AND tenant_id = ?
                            """,
                    OffsetDateTime.now(), metadata.partition(), metadata.offset(), replayId, tenantId);
        } catch (RuntimeException exception) {
            log.error("Kafka dead-letter replay was published but audit completion failed replayId={} eventId={} tenantId={} actorId={} publishedPartition={} publishedOffset={} failureType={}",
                    replayId, envelope.eventId(), tenantId, actorId, metadata.partition(), metadata.offset(),
                    exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Replay was published but its audit record could not be finalized", exception);
        }
        log.warn("Kafka dead-letter replay accepted serviceTopic={} eventId={} tenantId={} actorId={} dltPartition={} dltOffset={} publishedPartition={} publishedOffset={}",
                sourceTopic, envelope.eventId(), tenantId, actorId, partition, offset,
                metadata.partition(), metadata.offset());
        return new DeadLetterReplayResponse(replayId, sourceTopic, envelope.eventId(), tenantId,
                partition, offset, "REPLAYED", metadata.partition(), metadata.offset(), requestedAt, null);
    }

    @GetMapping("/history")
    @PreAuthorize("hasAuthority('messaging:replay') and hasAnyRole('OWNER', 'ADMIN')")
    public List<DeadLetterReplayResponse> history(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestParam(defaultValue = "50") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return jdbcTemplate.query("""
                        SELECT id, source_topic, event_id, tenant_id, dead_letter_partition,
                               dead_letter_offset, status, published_partition, published_offset,
                               requested_at, failure_type
                        FROM dead_letter_replay_audit
                        WHERE tenant_id = ?
                        ORDER BY requested_at DESC
                        LIMIT ?
                        """,
                (row, index) -> new DeadLetterReplayResponse(
                        row.getObject("id", UUID.class), row.getString("source_topic"),
                        row.getString("event_id"), row.getObject("tenant_id", UUID.class),
                        row.getInt("dead_letter_partition"), row.getLong("dead_letter_offset"),
                        row.getString("status"),
                        (Integer) row.getObject("published_partition"),
                        (Long) row.getObject("published_offset"),
                        row.getObject("requested_at", OffsetDateTime.class), row.getString("failure_type")),
                tenantId, safeLimit);
    }

    private ConsumerRecord<String, String> readRecord(TopicPartition topicPartition, long offset) {
        try (Consumer<String, String> consumer = consumerFactory.createConsumer(
                "bizledger-dlt-replay-" + UUID.randomUUID())) {
            consumer.assign(List.of(topicPartition));
            consumer.seek(topicPartition, offset);
            ConsumerRecords<String, String> records = consumer.poll(POLL_TIMEOUT);
            for (ConsumerRecord<String, String> record : records.records(topicPartition)) {
                if (record.offset() == offset) return record;
                if (record.offset() > offset) break;
            }
        } catch (RuntimeException exception) {
            log.warn("Kafka dead-letter lookup unavailable topic={} partition={} offset={} failureType={}",
                    topicPartition.topic(), topicPartition.partition(), offset,
                    exception.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dead-letter lookup is unavailable", exception);
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dead-letter record not found");
    }

    private EventEnvelope parseEnvelope(String payload) {
        try {
            EventEnvelope envelope = objectMapper.readValue(payload, EventEnvelope.class);
            if (envelope.eventId() == null || envelope.eventId().isBlank()
                    || envelope.tenantId() == null || envelope.eventType() == null
                    || envelope.data() == null) {
                throw new IllegalArgumentException("Required event envelope fields are missing");
            }
            UUID.fromString(envelope.tenantId());
            return envelope;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Dead-letter payload is not a replayable tenant event");
        }
    }

    public record DeadLetterReplayResponse(
            UUID replayId,
            String sourceTopic,
            String eventId,
            UUID tenantId,
            int deadLetterPartition,
            long deadLetterOffset,
            String status,
            Integer publishedPartition,
            Long publishedOffset,
            OffsetDateTime requestedAt,
            String failureType) { }
}
