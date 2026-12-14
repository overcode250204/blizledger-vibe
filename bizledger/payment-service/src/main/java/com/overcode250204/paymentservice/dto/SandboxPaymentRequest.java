package com.overcode250204.paymentservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SandboxPaymentRequest(
        @NotNull UUID invoiceId,
        @NotBlank @Size(max = 80) String idempotencyKey) {
}
