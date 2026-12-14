package com.overcode250204.auditservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.auditservice.entity.AuditEvent;
import com.overcode250204.auditservice.repository.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditExportService {
    private static final int PAGE_SIZE = 500;

    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;

    public void writeTenantEvents(UUID tenantId, OutputStream outputStream) throws IOException {
        int pageNumber = 0;
        Slice<AuditEvent> events;
        do {
            events = auditEventRepository.findByTenantIdOrderByTimestampAsc(
                    tenantId, PageRequest.of(pageNumber, PAGE_SIZE));
            for (AuditEvent event : events.getContent()) {
                outputStream.write(objectMapper.writeValueAsBytes(event));
                outputStream.write('\n');
            }
            pageNumber++;
        } while (events.hasNext());
        outputStream.flush();
    }
}
