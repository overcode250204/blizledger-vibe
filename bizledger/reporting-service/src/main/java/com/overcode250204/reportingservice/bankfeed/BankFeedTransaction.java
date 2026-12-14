package com.overcode250204.reportingservice.bankfeed;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Normalized transaction returned by a configured bank adapter. */
public record BankFeedTransaction(
        String transactionId,
        String paymentReference,
        BigDecimal amount,
        String currency,
        OffsetDateTime occurredAt) { }
