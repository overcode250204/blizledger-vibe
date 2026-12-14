package com.overcode250204.reportingservice.dto;

import java.time.OffsetDateTime;

public record BankFeedSyncResponse(
        String status,
        String provider,
        int fetchedCount,
        int importedCount,
        int duplicateCount,
        int unmatchedCount,
        int mismatchCount,
        String nextCursor,
        OffsetDateTime fromInclusive) { }
