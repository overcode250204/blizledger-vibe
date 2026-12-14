package com.overcode250204.auditservice.service;

import com.overcode250204.auditservice.entity.AuditEvent;
import com.overcode250204.auditservice.repository.AuditEventRepository;
import com.overcode250204.auditservice.exception.AuditEventNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditQueryServiceTest {

    @Mock
    private AuditEventRepository auditEventRepository;
    @InjectMocks
    private AuditQueryService auditQueryService;

    @Test
    void listUsesTenantScopedRepositoryQuery() {
        UUID tenantId = UUID.randomUUID();
        var pageable = PageRequest.of(0, 10);
        var page = new PageImpl<AuditEvent>(List.of(), pageable, 0);
        when(auditEventRepository.findByTenantId(tenantId, pageable)).thenReturn(page);

        assertSame(page, auditQueryService.listForTenant(tenantId, pageable));
        verify(auditEventRepository).findByTenantId(tenantId, pageable);
    }

    @Test
    void detailUsesIdAndTenantTogether() {
        UUID id = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        AuditEvent event = AuditEvent.builder().id(id).tenantId(tenantId).eventType("order.created").build();
        when(auditEventRepository.findByIdAndTenantId(id, tenantId)).thenReturn(Optional.of(event));

        assertSame(event, auditQueryService.getForTenant(tenantId, id));
        verify(auditEventRepository).findByIdAndTenantId(id, tenantId);
    }

    @Test
    void detailForMissingOrOtherTenantEventReturnsNotFound() {
        UUID id = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(auditEventRepository.findByIdAndTenantId(id, tenantId)).thenReturn(Optional.empty());

        AuditEventNotFoundException exception = assertThrows(AuditEventNotFoundException.class,
                () -> auditQueryService.getForTenant(tenantId, id));

        assertEquals("AUDIT-404", exception.code());
    }
}
