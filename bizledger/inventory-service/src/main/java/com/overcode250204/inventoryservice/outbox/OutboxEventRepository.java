package com.overcode250204.inventoryservice.outbox;


import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.domain.Pageable;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Catalog Service — local Spring Data JPA repository for outbox_events table.
 * Implements IOutboxEventRepository so OutboxHelper/OutboxPublisher from
 * bizledger-common can auto-wire this bean without any classpath conflict.
 */
@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Query("SELECT e FROM OutboxEvent e WHERE e.status = 'PENDING' "
            + "AND (e.nextAttemptAt IS NULL OR e.nextAttemptAt <= :now) ORDER BY e.createdAt ASC")
    List<OutboxEvent> findPending(@Param("now") OffsetDateTime now, Pageable pageable);

    List<OutboxEvent> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status, Pageable pageable);

    Optional<OutboxEvent> findByTenantIdAndEventId(UUID tenantId, String eventId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE outbox_event
            SET status = 'PENDING', retry_count = 0, next_attempt_at = :now, last_error = NULL,
                replay_count = replay_count + 1, last_replayed_at = :now, last_replayed_by = :actorId
            WHERE event_id = :eventId AND tenant_id = :tenantId AND status = 'FAILED'
            """, nativeQuery = true)
    int replayFailedEvent(@Param("eventId") String eventId, @Param("tenantId") UUID tenantId,
                          @Param("actorId") UUID actorId, @Param("now") OffsetDateTime now);
}
