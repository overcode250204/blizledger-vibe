package com.overcode250204.reportingservice.dto;

public record BankFeedStatusResponse(
        String status,
        boolean configured,
        String provider,
        long matchedCount,
        long unmatchedCount,
        long mismatchCount) { }
