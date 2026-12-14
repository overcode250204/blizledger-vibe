package com.overcode250204.paymentservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class PaymentGatewayUnavailableException extends BizLedgerException {

    public PaymentGatewayUnavailableException() {
        super(PaymentErrorCode.PAYMENT_PROVIDER_UNAVAILABLE);
    }
}
