package com.overcode250204.catalogservice.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record CreatePricingTierRequest(
        @Min(value = 1, message = "Minimum quantity must be greater than zero") int minQuantity,
        @NotNull @PositiveOrZero BigDecimal unitPrice) {
}
