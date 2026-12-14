package com.overcode250204.catalogservice.repository;

import com.overcode250204.catalogservice.entity.SearchReindexJob;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SearchReindexJobRepository extends JpaRepository<SearchReindexJob, UUID> {
    Optional<SearchReindexJob> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select job from SearchReindexJob job
            where job.status = 'QUEUED'
               or (job.status = 'RUNNING' and job.leaseUntil <= :now)
            order by job.createdAt asc
            """)
    List<SearchReindexJob> findClaimable(@Param("now") OffsetDateTime now, Pageable pageable);
}
