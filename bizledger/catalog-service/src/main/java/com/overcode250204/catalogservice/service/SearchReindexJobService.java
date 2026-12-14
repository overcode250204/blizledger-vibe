package com.overcode250204.catalogservice.service;

import com.overcode250204.catalogservice.dto.SearchReindexJobResponse;
import com.overcode250204.catalogservice.entity.SearchReindexJob;
import com.overcode250204.catalogservice.repository.ProductRepository;
import com.overcode250204.catalogservice.repository.SearchReindexJobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SearchReindexJobService {
    private static final int MAX_MANUAL_RETRIES = 5;

    private final SearchReindexJobRepository jobRepository;
    private final ProductRepository productRepository;

    @Transactional
    public SearchReindexJobResponse create(UUID tenantId, String type) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        SearchReindexJob job = new SearchReindexJob();
        job.setId(UUID.randomUUID());
        job.setTenantId(tenantId);
        job.setType(type);
        job.setStatus("QUEUED");
        job.setStage("INDEXING");
        job.setExpectedCount(productRepository.countByTenantId(tenantId));
        job.setProcessedCount(0);
        job.setIndexedCount(0);
        job.setAttemptCount(0);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        return SearchReindexJobResponse.from(jobRepository.save(job));
    }

    @Transactional(readOnly = true)
    public SearchReindexJobResponse get(UUID tenantId, UUID jobId) {
        return SearchReindexJobResponse.from(findTenantJob(tenantId, jobId));
    }

    @Transactional
    public SearchReindexJobResponse resume(UUID tenantId, UUID jobId) {
        SearchReindexJob job = findTenantJob(tenantId, jobId);
        if (!"FAILED".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only failed reindex jobs can be resumed");
        }
        if (job.getAttemptCount() >= MAX_MANUAL_RETRIES) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Reindex retry limit reached");
        }
        job.setAttemptCount(job.getAttemptCount() + 1);
        job.setStatus("QUEUED");
        job.setLastError(null);
        job.setLeaseUntil(null);
        job.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return SearchReindexJobResponse.from(jobRepository.save(job));
    }

    private SearchReindexJob findTenantJob(UUID tenantId, UUID jobId) {
        return jobRepository.findByIdAndTenantId(jobId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reindex job not found"));
    }
}
