package com.overcode250204.identityservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class AuthSessionRevocationUnavailableException extends BizLedgerException {
    public AuthSessionRevocationUnavailableException(Throwable cause) {
        super(IdentityErrorCode.AUTH_REVOCATION_UNAVAILABLE,
                "Authentication session service is temporarily unavailable", cause);
    }
}
