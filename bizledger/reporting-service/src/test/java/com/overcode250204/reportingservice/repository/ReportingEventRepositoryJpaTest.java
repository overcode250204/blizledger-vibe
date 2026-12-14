package com.overcode250204.reportingservice.repository;

import com.overcode250204.reportingservice.entity.ReportingEvent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.cloud.config.import-check.enabled=false",
        "spring.config.import=optional:configserver:http://localhost:8888",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ReportingEventRepositoryJpaTest {
    @Autowired ReportingEventRepository repository;

    @Test
    void readsOnlyEventsForRequestedTenantAndType() {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        repository.saveAll(List.of(
                event("a-approved", tenantA, "order.approved"),
                event("a-cancelled", tenantA, "order.cancelled"),
                event("b-approved", tenantB, "order.approved")));

        var result = repository.findByTenantIdAndEventTypeInOrderByOccurredAtAscEventIdAsc(
                tenantA, List.of("order.approved"));

        assertEquals(1, result.size());
        assertEquals("a-approved", result.getFirst().getEventId());
    }

    private static ReportingEvent event(String id, UUID tenant, String eventType) {
        return ReportingEvent.builder().eventId(id).tenantId(tenant).eventType(eventType)
                .occurredAt(OffsetDateTime.now()).build();
    }
}
