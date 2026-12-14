package com.overcode250204.auditservice.service;

import com.overcode250204.auditservice.entity.AuditEvent;
import com.overcode250204.auditservice.exception.AuditEventNotFoundException;
import com.overcode250204.auditservice.repository.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditQueryService {

    private final AuditEventRepository auditEventRepository;

    @Transactional(readOnly = true)
    public Page<AuditEvent> listForTenant(UUID tenantId, Pageable pageable) {
        return auditEventRepository.findByTenantId(tenantId, pageable);
    }

    @Transactional(readOnly = true)
    public AuditEvent getForTenant(UUID tenantId, UUID auditEventId) {
        return auditEventRepository.findByIdAndTenantId(auditEventId, tenantId)
                .orElseThrow(() -> new AuditEventNotFoundException(auditEventId));
    }
}
