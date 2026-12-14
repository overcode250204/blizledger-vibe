package com.overcode250204.paymentservice.gateway;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentAuthorizationRequest(
        UUID tenantId,
        UUID invoiceId,
        BigDecimal amount,
        String method,
        String referenceNo) {
}
