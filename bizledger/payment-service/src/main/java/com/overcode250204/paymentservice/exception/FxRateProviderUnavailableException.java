package com.overcode250204.paymentservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class FxRateProviderUnavailableException extends BizLedgerException {
    public FxRateProviderUnavailableException() {
        super(PaymentErrorCode.FX_RATE_PROVIDER_UNAVAILABLE);
    }
}
