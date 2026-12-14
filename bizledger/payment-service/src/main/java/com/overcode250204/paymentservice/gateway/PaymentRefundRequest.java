package com.overcode250204.paymentservice.gateway;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentRefundRequest(
        UUID tenantId,
        UUID paymentId,
        UUID invoiceId,
        BigDecimal amount,
        String referenceNo) {
}
