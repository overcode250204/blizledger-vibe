package com.overcode250204.paymentservice.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "outbox_event")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutboxEvent {
    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false, unique = true)
    private String eventId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(nullable = false)
    private String topic;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(nullable = false)
    private String status;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "next_attempt_at")
    private OffsetDateTime nextAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "replay_count", nullable = false)
    private int replayCount;

    @Column(name = "last_replayed_at")
    private OffsetDateTime lastReplayedAt;

    @Column(name = "last_replayed_by")
    private UUID lastReplayedBy;

    public static OutboxEvent pending(String eventId, String eventType, String topic, String payload) {
        return OutboxEvent.builder()
                .id(UUID.randomUUID())
                .eventId(eventId)
                .eventType(eventType)
                .topic(topic)
                .payload(payload)
                .status("PENDING")
                .retryCount(0)
                .replayCount(0)
                .createdAt(OffsetDateTime.now())
                .nextAttemptAt(OffsetDateTime.now())
                .build();
    }
}
