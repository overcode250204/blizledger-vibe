package com.overcode250204.apigatewayservice.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

import com.overcode250204.common.security.GatewayIdentityContextSigner;
import java.time.Instant;

@Configuration
public class GatewayConfig {
    @Bean
    public KeyResolver userKeyResolver(@Value("${bizledger.gateway.shared-secret:}") String sharedSecret) {
        return exchange -> {
            try {
                var identity = GatewayIdentityContextSigner.verify(
                        exchange.getRequest().getHeaders().getFirst("X-BizLedger-Identity"),
                        sharedSecret,
                        Instant.now());
                return Mono.just("tenant:" + identity.tenantId());
            } catch (RuntimeException exception) {
                return Mono.error(new IllegalStateException("Verified tenant identity is required for rate limiting"));
            }
        };
    }
}
