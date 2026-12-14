package com.overcode250204.reportingservice.dto;

public record BankFeedImportSummary(
        int importedCount,
        int duplicateCount,
        int unmatchedCount,
        int mismatchCount) { }
