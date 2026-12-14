package com.overcode250204.paymentservice.security;

import com.overcode250204.paymentservice.entity.PaymentWebhookEvent;
import com.overcode250204.paymentservice.exception.PaymentGatewayUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

@Component
public class PaymentWebhookSigner {

    private final byte[] secret;

    public PaymentWebhookSigner(@Value("${payment.sandbox.webhook-secret:}") String secret) {
        this.secret = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(PaymentWebhookEvent event) {
        if (secret.length < 32) {
            throw new PaymentGatewayUnavailableException();
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonicalPayload(event)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to sign payment webhook event.", exception);
        }
    }

    public boolean verify(PaymentWebhookEvent event, String suppliedSignature) {
        if (suppliedSignature == null || suppliedSignature.isBlank()) {
            return false;
        }
        byte[] expected = sign(event).getBytes(StandardCharsets.US_ASCII);
        byte[] supplied = suppliedSignature.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, supplied);
    }

    private static byte[] canonicalPayload(PaymentWebhookEvent event) {
        String amount = event.amount().stripTrailingZeros().toPlainString();
        String payload = String.join("\n",
                event.eventId(),
                event.referenceNo(),
                event.tenantId().toString(),
                event.invoiceId().toString(),
                amount,
                event.status());
        return payload.getBytes(StandardCharsets.UTF_8);
    }
}
