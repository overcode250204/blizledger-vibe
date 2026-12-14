package com.overcode250204.common.messaging;

import java.time.OffsetDateTime;

public record OutboxReplayResponse(String eventId, String status, int replayCount, OffsetDateTime replayedAt) { }
