package com.overcode250204.paymentservice.gateway;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;

import java.nio.charset.StandardCharsets;

@Configuration
public class PaymentGatewayConfiguration {

    @Bean
    @ConditionalOnProperty(name = "payment.sandbox.enabled", havingValue = "true")
    PaymentGateway sandboxPaymentGateway(
            @Value("${payment.sandbox.webhook-secret:}") String webhookSecret) {
        if (webhookSecret == null || webhookSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "A payment sandbox webhook secret of at least 32 bytes is required when sandbox mode is enabled.");
        }
        return new SandboxPaymentGateway();
    }

    @Bean
    @ConditionalOnMissingBean(PaymentGateway.class)
    PaymentGateway unavailablePaymentGateway() {
        return new UnavailablePaymentGateway();
    }
}
