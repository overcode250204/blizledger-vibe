package com.overcode250204.common.messaging;

import java.time.OffsetDateTime;

public record OutboxFailedEventResponse(
        String eventId,
        String eventType,
        String topic,
        int retryCount,
        int replayCount,
        String lastError,
        OffsetDateTime createdAt,
        OffsetDateTime lastReplayedAt) { }
