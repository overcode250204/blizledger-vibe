package com.overcode250204.paymentservice.gateway;

public record PaymentAuthorizationResult(
        boolean approved,
        String providerReference,
        String message) {
}
