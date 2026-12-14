package com.overcode250204.identityservice.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Catalog Service — local Spring Data JPA repository for outbox_events table.
 * Implements IOutboxEventRepository so OutboxHelper/OutboxPublisher from
 * bizledger-common can auto-wire this bean without any classpath conflict.
 */
@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Query("SELECT e FROM OutboxEvent e WHERE e.status = 'PENDING' ORDER BY e.createdAt ASC LIMIT 100")
    List<OutboxEvent> findPending();

    /** Reads only envelopes owned by the signed tenant. The JSON predicate is pushed into PostgreSQL. */
    @Query(value = "SELECT * FROM outbox_event " +
            "WHERE CAST(payload AS jsonb) ->> 'tenantId' = :tenantId " +
            "ORDER BY created_at ASC LIMIT :limit OFFSET :offset", nativeQuery = true)
    List<OutboxEvent> findTenantEvents(@Param("tenantId") String tenantId,
                                       @Param("limit") int limit,
                                       @Param("offset") int offset);

    @Query(value = "SELECT COUNT(*) FROM outbox_event " +
            "WHERE CAST(payload AS jsonb) ->> 'tenantId' = :tenantId", nativeQuery = true)
    long countTenantEvents(@Param("tenantId") String tenantId);
}
