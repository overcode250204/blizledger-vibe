package com.overcode250204.reportingservice.service;

import com.overcode250204.reportingservice.entity.ReportingEvent;
import com.overcode250204.reportingservice.repository.ReportingEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReportingEventService {
    private final ReportingEventRepository eventRepository;

    @Transactional
    public void record(ReportingEvent event) {
        if (event.getEventId() == null || event.getEventId().isBlank()
                || event.getTenantId() == null || event.getEventType() == null || event.getOccurredAt() == null) {
            throw new IllegalArgumentException("Reporting event is missing required envelope fields");
        }
        if (eventRepository.existsById(event.getEventId())) return;
        eventRepository.save(event);
    }
}
