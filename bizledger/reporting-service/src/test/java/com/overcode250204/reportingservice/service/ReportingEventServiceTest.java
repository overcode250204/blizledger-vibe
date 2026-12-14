package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.entity.ReportingEvent;
import com.overcode250204.reportingservice.repository.ReportingEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportingEventServiceTest {
    @Mock ReportingEventRepository repository;

    @Test
    void doesNotInsertAnAlreadyProjectedEvent() {
        ReportingEventService service = new ReportingEventService(repository);
        ReportingEvent event = ReportingEvent.builder().eventId("evt-1").tenantId(UUID.randomUUID())
                .eventType("order.approved").occurredAt(OffsetDateTime.now()).build();
        when(repository.existsById("evt-1")).thenReturn(true);

        service.record(event);

        verify(repository, never()).save(event);
    }
}
