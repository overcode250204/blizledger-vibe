package com.overcode250204.identityservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class InvalidRefreshTokenException extends BizLedgerException {
    public InvalidRefreshTokenException() {
        super(IdentityErrorCode.REFRESH_TOKEN_INVALID);
    }
}
