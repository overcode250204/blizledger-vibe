package com.overcode250204.reportingservice.repository;

import com.overcode250204.reportingservice.entity.ReportingEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.Optional;

public interface ReportingEventRepository extends JpaRepository<ReportingEvent, String> {
    Optional<ReportingEvent> findFirstByTenantIdAndReferenceNoAndEventTypeOrderByOccurredAtDesc(
            UUID tenantId, String referenceNo, String eventType);

    Optional<ReportingEvent> findByIdAndTenantIdAndEventType(String eventId, UUID tenantId, String eventType);

    List<ReportingEvent> findByTenantIdAndEventTypeInOrderByOccurredAtAscEventIdAsc(
            UUID tenantId, Collection<String> eventTypes);

    List<ReportingEvent> findByTenantIdAndEventTypeInAndOccurredAtGreaterThanEqualAndOccurredAtLessThanOrderByOccurredAtAscEventIdAsc(
            UUID tenantId, Collection<String> eventTypes, OffsetDateTime fromInclusive, OffsetDateTime toExclusive);
}
