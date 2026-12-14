package com.overcode250204.paymentservice.config;

import com.overcode250204.paymentservice.exception.FxRateProviderUnavailableException;
import com.overcode250204.paymentservice.gateway.FxRateProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PaymentFxProviderConfiguration {
    @Bean
    @ConditionalOnMissingBean(FxRateProvider.class)
    FxRateProvider unavailableFxRateProvider() {
        return (tenantId, baseCurrency) -> {
            throw new FxRateProviderUnavailableException();
        };
    }
}
