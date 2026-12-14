package com.overcode250204.paymentservice.gateway;

public interface PaymentGateway {

    PaymentAuthorizationResult createIntent(PaymentAuthorizationRequest request);

    PaymentAuthorizationResult authorize(PaymentAuthorizationRequest request);

    PaymentAuthorizationResult refund(PaymentRefundRequest request);

    default boolean isSandbox() {
        return false;
    }
}
