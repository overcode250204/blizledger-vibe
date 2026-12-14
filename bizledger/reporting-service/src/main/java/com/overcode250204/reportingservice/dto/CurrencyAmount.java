package com.overcode250204.reportingservice.dto;

import java.math.BigDecimal;

public record CurrencyAmount(String currency, BigDecimal amount) {
}
