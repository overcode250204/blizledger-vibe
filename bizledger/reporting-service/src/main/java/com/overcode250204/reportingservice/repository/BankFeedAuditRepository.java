package com.overcode250204.reportingservice.repository;

import com.overcode250204.reportingservice.entity.BankFeedAuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.UUID;

public interface BankFeedAuditRepository extends JpaRepository<BankFeedAuditEvent, UUID> {
    List<BankFeedAuditEvent> findByTenantIdOrderByOccurredAtDesc(UUID tenantId, Pageable pageable);
}
