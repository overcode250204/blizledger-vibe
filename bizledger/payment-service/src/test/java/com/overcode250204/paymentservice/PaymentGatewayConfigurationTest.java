package com.overcode250204.paymentservice;

import com.overcode250204.paymentservice.exception.PaymentGatewayUnavailableException;
import com.overcode250204.paymentservice.gateway.PaymentAuthorizationRequest;
import com.overcode250204.paymentservice.gateway.PaymentGateway;
import com.overcode250204.paymentservice.gateway.PaymentGatewayConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentGatewayConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PaymentGatewayConfiguration.class);

    @Test
    void sandboxAdapterIsUnavailableUnlessExplicitlyEnabled() {
        contextRunner.run(context -> {
            PaymentGateway gateway = context.getBean(PaymentGateway.class);
            assertFalse(gateway.isSandbox());
            assertThrows(PaymentGatewayUnavailableException.class, () -> gateway.authorize(request("SANDBOX")));
        });
    }

    @Test
    void explicitSandboxConfigurationAcceptsOnlySandboxMethod() {
        contextRunner.withPropertyValues(
                "payment.sandbox.enabled=true",
                "payment.sandbox.webhook-secret=test-only-sandbox-webhook-secret-32-bytes-minimum").run(context -> {
            PaymentGateway gateway = context.getBean(PaymentGateway.class);
            assertTrue(gateway.isSandbox());
            assertTrue(gateway.authorize(request("SANDBOX")).approved());
            assertFalse(gateway.authorize(request("CARD")).approved());
        });
    }

    @Test
    void sandboxModeFailsToStartWithoutStrongWebhookSecret() {
        contextRunner.withPropertyValues("payment.sandbox.enabled=true").run(context ->
                assertNotNull(context.getStartupFailure()));
    }

    private static PaymentAuthorizationRequest request(String method) {
        return new PaymentAuthorizationRequest(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("10.00"), method, "reference-1");
    }
}
