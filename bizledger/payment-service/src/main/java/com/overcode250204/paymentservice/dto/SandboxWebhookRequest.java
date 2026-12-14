package com.overcode250204.paymentservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SandboxWebhookRequest(
        @NotBlank @Size(max = 80) String idempotencyKey) {
}
