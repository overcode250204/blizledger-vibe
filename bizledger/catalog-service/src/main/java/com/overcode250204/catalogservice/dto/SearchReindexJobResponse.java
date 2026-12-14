package com.overcode250204.catalogservice.dto;

import com.overcode250204.catalogservice.entity.SearchReindexJob;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SearchReindexJobResponse(
        UUID jobId,
        String type,
        String status,
        String stage,
        int progressPercent,
        long processedCount,
        long expectedCount,
        long indexedCount,
        int attemptCount,
        String lastError,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime completedAt) {

    public static SearchReindexJobResponse from(SearchReindexJob job) {
        int progress = "COMPLETED".equals(job.getStatus())
                ? 100
                : job.getExpectedCount() == 0
                    ? 0
                    : (int) Math.min(99, Math.floor((double) job.getProcessedCount() / job.getExpectedCount() * 99));
        return new SearchReindexJobResponse(
                job.getId(), job.getType(), job.getStatus().toLowerCase(java.util.Locale.ROOT),
                job.getStage().toLowerCase(java.util.Locale.ROOT), progress,
                job.getProcessedCount(), job.getExpectedCount(), job.getIndexedCount(),
                job.getAttemptCount(), job.getLastError(), job.getCreatedAt(), job.getUpdatedAt(), job.getCompletedAt());
    }
}
