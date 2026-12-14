package com.overcode250204.common.messaging;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

public final class OutboxRetryPolicy {
    private OutboxRetryPolicy() { }

    public static OffsetDateTime nextAttemptAt(OffsetDateTime now, int retryCount,
            long initialDelayMs, long maximumDelayMs) {
        if (retryCount < 1 || initialDelayMs < 1 || maximumDelayMs < initialDelayMs) {
            throw new IllegalArgumentException("Invalid outbox retry policy configuration");
        }
        int shift = Math.min(retryCount - 1, 30);
        long delay = initialDelayMs > (maximumDelayMs >> shift)
                ? maximumDelayMs
                : Math.min(maximumDelayMs, initialDelayMs << shift);
        return now.plus(delay, ChronoUnit.MILLIS);
    }

    public static String failureSummary(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getName();
    }
}
