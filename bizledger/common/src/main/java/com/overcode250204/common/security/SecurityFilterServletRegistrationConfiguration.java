package com.overcode250204.common.security;

import com.overcode250204.common.web.RequestLoggingFilter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Keeps security and logging filters inside Spring Security's ordered filter chain only. */
@Configuration
public class SecurityFilterServletRegistrationConfiguration {

    @Bean
    FilterRegistrationBean<InternalGatewayAuthenticationFilter> internalGatewayServletRegistration(
            InternalGatewayAuthenticationFilter filter) {
        FilterRegistrationBean<InternalGatewayAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    @ConditionalOnBean(RequestLoggingFilter.class)
    FilterRegistrationBean<RequestLoggingFilter> requestLoggingServletRegistration(RequestLoggingFilter filter) {
        FilterRegistrationBean<RequestLoggingFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
