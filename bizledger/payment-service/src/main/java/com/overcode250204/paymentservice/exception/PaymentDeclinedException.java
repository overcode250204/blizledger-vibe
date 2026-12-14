package com.overcode250204.paymentservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class PaymentDeclinedException extends BizLedgerException {

    public PaymentDeclinedException(String detail) {
        super(PaymentErrorCode.PAYMENT_DECLINED, detail);
    }
}
