package com.overcode250204.paymentservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class InvalidPaymentWebhookSignatureException extends BizLedgerException {

    public InvalidPaymentWebhookSignatureException() {
        super(PaymentErrorCode.INVALID_WEBHOOK_SIGNATURE);
    }
}
