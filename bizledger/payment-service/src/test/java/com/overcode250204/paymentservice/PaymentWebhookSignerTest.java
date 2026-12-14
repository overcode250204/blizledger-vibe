package com.overcode250204.paymentservice;

import com.overcode250204.paymentservice.entity.PaymentWebhookEvent;
import com.overcode250204.paymentservice.security.PaymentWebhookSigner;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentWebhookSignerTest {

    @Test
    void signatureVerifiesOnlyForTheSignedEvent() {
        PaymentWebhookSigner signer = new PaymentWebhookSigner(
                "test-only-sandbox-webhook-secret-32-bytes-minimum");
        PaymentWebhookEvent event = new PaymentWebhookEvent(
                "event-1", "sandbox:key-1", UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "SUCCESS");

        String signature = signer.sign(event);

        assertTrue(signer.verify(event, signature));
        assertFalse(signer.verify(new PaymentWebhookEvent(
                event.eventId(), event.referenceNo(), event.tenantId(), event.invoiceId(),
                new BigDecimal("101.00"), event.status()), signature));
        assertFalse(signer.verify(event, "invalid"));
    }
}
