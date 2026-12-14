package com.overcode250204.paymentservice.gateway;

final class SandboxPaymentGateway implements PaymentGateway {

    @Override
    public PaymentAuthorizationResult createIntent(PaymentAuthorizationRequest request) {
        if (!"SANDBOX".equals(request.method())) {
            return new PaymentAuthorizationResult(false, null, "Sandbox accepts only the SANDBOX method.");
        }
        return new PaymentAuthorizationResult(true, request.referenceNo(), "Sandbox intent created.");
    }

    @Override
    public PaymentAuthorizationResult authorize(PaymentAuthorizationRequest request) {
        if (!"SANDBOX".equals(request.method())) {
            return new PaymentAuthorizationResult(false, null, "Sandbox accepts only the SANDBOX method.");
        }
        return new PaymentAuthorizationResult(true, request.referenceNo(), "Sandbox payment approved.");
    }

    @Override
    public PaymentAuthorizationResult refund(PaymentRefundRequest request) {
        return new PaymentAuthorizationResult(
                true,
                "sandbox-refund:" + request.referenceNo(),
                "Sandbox refund approved.");
    }

    @Override
    public boolean isSandbox() {
        return true;
    }
}
