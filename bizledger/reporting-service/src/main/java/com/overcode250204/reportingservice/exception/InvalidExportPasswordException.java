package com.overcode250204.reportingservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class InvalidExportPasswordException extends BizLedgerException {
    public InvalidExportPasswordException() {
        super(ReportingErrorCode.INVALID_EXPORT_PASSWORD);
    }
}
