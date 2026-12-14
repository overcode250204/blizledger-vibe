package com.overcode250204.reportingservice.exception;

import com.overcode250204.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ReportingErrorCode implements ErrorCode {
    INVALID_DATE_RANGE("REPORTING-301", "Reporting date range is invalid", HttpStatus.BAD_REQUEST),
    INVALID_EXPORT_PASSWORD("REPORTING-302", "Export password must contain at least 12 characters", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus status;

    ReportingErrorCode(String code, String message, HttpStatus status) {
        this.code = code;
        this.message = message;
        this.status = status;
    }

    @Override public String getCode() { return code; }
    @Override public String getMessage() { return message; }
    @Override public HttpStatus getHttpStatus() { return status; }
}
