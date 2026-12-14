package com.overcode250204.catalogservice.dto;

public record SearchReindexResult(
        String operationId,
        String type,
        String status,
        int indexedCount,
        int deletedCount,
        long durationMillis) {
}
