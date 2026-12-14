package com.overcode250204.paymentservice.gateway;

import com.overcode250204.paymentservice.exception.PaymentGatewayUnavailableException;

final class UnavailablePaymentGateway implements PaymentGateway {

    @Override
    public PaymentAuthorizationResult createIntent(PaymentAuthorizationRequest request) {
        throw new PaymentGatewayUnavailableException();
    }

    @Override
    public PaymentAuthorizationResult authorize(PaymentAuthorizationRequest request) {
        throw new PaymentGatewayUnavailableException();
    }

    @Override
    public PaymentAuthorizationResult refund(PaymentRefundRequest request) {
        throw new PaymentGatewayUnavailableException();
    }
}
