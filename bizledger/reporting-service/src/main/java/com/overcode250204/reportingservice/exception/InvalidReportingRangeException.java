package com.overcode250204.reportingservice.exception;

import com.overcode250204.common.exception.BizLedgerException;

public class InvalidReportingRangeException extends BizLedgerException {
    public InvalidReportingRangeException(String detail) {
        super(ReportingErrorCode.INVALID_DATE_RANGE, detail);
    }
}
