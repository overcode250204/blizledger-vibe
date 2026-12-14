package com.overcode250204.reportingservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ManualBankReconciliationRequest(
        @NotBlank @Size(max = 100) String paymentEventId,
        @NotBlank @Size(max = 500) String reason) { }
