package com.overcode250204.paymentservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

public record CreateSubscriptionRequest(
        @NotBlank String plan,
        @NotBlank String customer,
        @NotNull @DecimalMin(value = "0.0000", inclusive = false) @Digits(integer = 14, fraction = 4) BigDecimal amount,
        @NotBlank @Pattern(regexp = "(?i)[A-Z]{3}") String currency,
        @Pattern(regexp = "(?i)(MONTHLY|YEARLY)") String billingCycle) {
}
