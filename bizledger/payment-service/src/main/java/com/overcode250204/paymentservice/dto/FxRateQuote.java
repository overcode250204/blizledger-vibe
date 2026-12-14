package com.overcode250204.paymentservice.dto;

import java.math.BigDecimal;

public record FxRateQuote(String currency, String code, BigDecimal rate, BigDecimal change24h) { }
