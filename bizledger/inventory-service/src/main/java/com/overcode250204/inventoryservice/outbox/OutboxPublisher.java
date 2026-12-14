package com.overcode250204.inventoryservice.outbox;

import com.overcode250204.common.messaging.OutboxRetryPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * OutboxPublisher — shared scheduled publisher for the Transactional Outbox
 * pattern.
 * ────────────────────────────────────────────────────────────────────────────────────
 * All Java microservices share this single implementation via bizledger-common.
 * Each service brings its own OutboxEventRepository bean (backed by its own DB
 * schema).
 *
 * Spring auto-wires the correct OutboxEventRepository instance from each
 * service's
 * application context, so the publisher always queries that service's
 * outbox_events table.
 *
 * Lifecycle: PENDING → PUBLISHED | FAILED (after 5 retries)
 *
 * Interview note:
 * "We extract the outbox publisher to the shared library to enforce a single,
 * audited implementation of the at-least-once Kafka delivery guarantee.
 * Configuration (fixedDelay) can be overridden per-service
 * via @ConditionalOnProperty."
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxPublisher {

    @Value("${bizledger.outbox.max-retries:5}")
    private int maxRetries;
    @Value("${bizledger.outbox.initial-backoff-ms:1000}")
    private long initialBackoffMs;
    @Value("${bizledger.outbox.maximum-backoff-ms:60000}")
    private long maximumBackoffMs;

    private final OutboxEventRepository outboxRepository;

    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelayString = "${bizledger.outbox.poll-interval-ms:2000}")
    @Transactional
    public void publishEvents() {
        List<OutboxEvent> events = outboxRepository.findPending(OffsetDateTime.now(), PageRequest.of(0, 100));
        if (events.isEmpty()) {
            return;
        }

        log.debug("[Outbox] Polled {} pending events to publish", events.size());

        for (OutboxEvent event : events) {
            try {
                // Block until broker ack — At-least-once delivery guarantee
                kafkaTemplate.send(event.getTopic(), event.getEventId(), event.getPayload()).get();

                event.setStatus("PUBLISHED");
                event.setPublishedAt(OffsetDateTime.now());
                event.setNextAttemptAt(null);
                event.setLastError(null);
                outboxRepository.save(event);

                log.info("[Outbox] Published event | eventId={} type={} topic={}",
                        event.getEventId(), event.getEventType(), event.getTopic());

            } catch (Exception e) {
                event.setRetryCount(event.getRetryCount() + 1);
                event.setLastError(OutboxRetryPolicy.failureSummary(e));
                if (event.getRetryCount() >= maxRetries) {
                    event.setStatus("FAILED");
                    event.setNextAttemptAt(null);
                    log.warn("[Outbox] Event moved to FAILED after {} attempts | eventId={} failureType={}",
                            maxRetries, event.getEventId(), event.getLastError());
                } else {
                    event.setNextAttemptAt(OutboxRetryPolicy.nextAttemptAt(
                            OffsetDateTime.now(), event.getRetryCount(), initialBackoffMs, maximumBackoffMs));
                    log.warn("[Outbox] Publish failed | eventId={} attempt={}/{} retryAt={} failureType={}",
                            event.getEventId(), event.getRetryCount(), maxRetries,
                            event.getNextAttemptAt(), event.getLastError());
                }
                outboxRepository.save(event);
            }
        }
    }
}
