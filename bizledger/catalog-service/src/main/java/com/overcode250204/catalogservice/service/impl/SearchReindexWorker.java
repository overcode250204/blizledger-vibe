package com.overcode250204.catalogservice.service.impl;

import com.overcode250204.catalogservice.document.ProductDocument;
import com.overcode250204.catalogservice.elasticsearch.ProductSearchRepository;
import com.overcode250204.catalogservice.entity.Product;
import com.overcode250204.catalogservice.entity.SearchReindexJob;
import com.overcode250204.catalogservice.repository.ProductRepository;
import com.overcode250204.catalogservice.repository.SearchReindexJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class SearchReindexWorker {
    private static final int BATCH_SIZE = 500;
    private static final int MAX_ATTEMPTS = 5;

    private final SearchReindexJobRepository jobRepository;
    private final ProductRepository productRepository;
    private final ProductSearchRepository searchRepository;
    private final ProductSearchService productSearchService;
    private final PlatformTransactionManager transactionManager;

    @Scheduled(fixedDelayString = "${bizledger.search.reindex.poll-interval-ms:1000}")
    public void processNextBatch() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        UUID jobId = transaction.execute(status -> {
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            List<SearchReindexJob> claimable = jobRepository.findClaimable(now, PageRequest.of(0, 1));
            if (claimable.isEmpty()) return null;
            SearchReindexJob job = claimable.get(0);
            if ("RUNNING".equals(job.getStatus())) {
                if (job.getAttemptCount() >= MAX_ATTEMPTS) {
                    job.setStatus("FAILED");
                    job.setLastError("WorkerLeaseExpired");
                    job.setLeaseUntil(null);
                    job.setUpdatedAt(now);
                    jobRepository.save(job);
                    return null;
                }
                job.setAttemptCount(job.getAttemptCount() + 1);
            }
            job.setStatus("RUNNING");
            job.setLeaseUntil(now.plusMinutes(2));
            job.setUpdatedAt(now);
            jobRepository.save(job);
            return job.getId();
        });
        if (jobId == null) return;

        try {
            processBatch(jobId, transaction);
        } catch (Exception exception) {
            String errorCode = exception.getClass().getSimpleName();
            log.error("Search reindex job {} failed with {}", jobId, errorCode);
            transaction.executeWithoutResult(status -> {
                jobRepository.findById(jobId).ifPresent(job -> {
                    job.setStatus("FAILED");
                    job.setStage("INDEXING");
                    job.setLastError(errorCode.length() > 128 ? errorCode.substring(0, 128) : errorCode);
                    job.setLeaseUntil(null);
                    job.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
                    jobRepository.save(job);
                });
            });
        }
    }

    private void processBatch(UUID jobId, TransactionTemplate transaction) {
        SearchReindexJob job = jobRepository.findById(jobId).orElseThrow();
        if ("COMPLETED".equals(job.getStage())) return;

        List<Product> products = job.getCursorProductId() == null
                ? productRepository.findTop500ByTenantIdOrderByIdAsc(job.getTenantId())
                : productRepository.findTop500ByTenantIdAndIdGreaterThanOrderByIdAsc(
                        job.getTenantId(), job.getCursorProductId());
        if (products.isEmpty()) {
            transaction.executeWithoutResult(status -> {
                SearchReindexJob current = jobRepository.findById(jobId).orElseThrow();
                current.setStatus("COMPLETED");
                current.setStage("COMPLETED");
                current.setLastError(null);
                current.setLeaseUntil(null);
                current.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
                current.setUpdatedAt(current.getCompletedAt());
                jobRepository.save(current);
            });
            return;
        }

        List<ProductDocument> documents = products.stream().map(productSearchService::toDocument).toList();
        Map<String, ProductDocument> currentById = new HashMap<>();
        searchRepository.findAllById(documents.stream().map(ProductDocument::getId).toList())
                .forEach(document -> currentById.put(document.getId(), document));
        List<ProductDocument> toWrite = new ArrayList<>(documents.size());
        for (ProductDocument document : documents) {
            ProductDocument indexed = currentById.get(document.getId());
            if ("full".equals(job.getType()) || !productSearchService.sameContent(indexed, document)) {
                toWrite.add(document);
            }
        }
        if (!toWrite.isEmpty()) {
            searchRepository.saveAll(toWrite);
        }

        UUID cursor = products.get(products.size() - 1).getId();
        transaction.executeWithoutResult(status -> {
            SearchReindexJob current = jobRepository.findById(jobId).orElseThrow();
            current.setCursorProductId(cursor);
            current.setProcessedCount(current.getProcessedCount() + products.size());
            current.setIndexedCount(current.getIndexedCount() + toWrite.size());
            current.setStatus("QUEUED");
            current.setLeaseUntil(null);
            current.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
            jobRepository.save(current);
        });
    }
}
