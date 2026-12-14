package com.overcode250204.paymentservice.entity;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentWebhookEvent(
        String eventId,
        String referenceNo,
        UUID tenantId,
        UUID invoiceId,
        BigDecimal amount,
        String status) {
}
