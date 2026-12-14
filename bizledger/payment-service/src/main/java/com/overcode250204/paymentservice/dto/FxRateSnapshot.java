package com.overcode250204.paymentservice.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record FxRateSnapshot(
        String baseCurrency,
        List<FxRateQuote> rates,
        OffsetDateTime updatedAt,
        String source,
        String mode) {
    public FxRateSnapshot {
        rates = rates == null ? List.of() : List.copyOf(rates);
    }
}
