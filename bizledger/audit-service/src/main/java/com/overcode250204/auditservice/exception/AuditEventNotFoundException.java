package com.overcode250204.auditservice.exception;

import com.overcode250204.common.exception.ResourceNotFoundException;

import java.util.UUID;

public class AuditEventNotFoundException extends ResourceNotFoundException {
    public AuditEventNotFoundException(UUID eventId) {
        super(AuditErrorCode.AUDIT_EVENT_NOT_FOUND, "Audit event not found: " + eventId);
    }
}
