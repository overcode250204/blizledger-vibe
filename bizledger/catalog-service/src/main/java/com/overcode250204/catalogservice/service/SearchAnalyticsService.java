package com.overcode250204.catalogservice.service;

import com.overcode250204.catalogservice.entity.SearchQueryEvent;
import com.overcode250204.catalogservice.entity.SearchClickEvent;
import com.overcode250204.catalogservice.entity.SearchResultExposure;
import com.overcode250204.catalogservice.exception.InvalidCatalogInputException;
import com.overcode250204.catalogservice.repository.SearchClickAnalyticsProjection;
import com.overcode250204.catalogservice.repository.SearchClickEventRepository;
import com.overcode250204.catalogservice.repository.SearchAnalyticsProjection;
import com.overcode250204.catalogservice.repository.SearchResultExposureRepository;
import com.overcode250204.catalogservice.repository.SearchQueryEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SearchAnalyticsService {
    private static final int QUERY_MAX_LENGTH = 256;
    private static final int TOP_QUERY_LIMIT = 10;

    private final SearchQueryEventRepository repository;
    private final SearchResultExposureRepository exposureRepository;
    private final SearchClickEventRepository clickRepository;

    @Value("${bizledger.search.analytics.retention-days:90}")
    private int retentionDays;

    public UUID recordSearch(UUID tenantId, String query, Collection<String> resultProductIds) {
        if (query == null || query.isBlank()) return null;
        String normalized = normalize(query);
        UUID searchEventId = UUID.randomUUID();
        try {
            repository.save(SearchQueryEvent.builder()
                    .id(searchEventId)
                    .tenantId(tenantId)
                    .queryText(normalized)
                    .resultCount(resultProductIds.size())
                    .searchedAt(OffsetDateTime.now(ZoneOffset.UTC))
                    .build());
            List<SearchResultExposure> exposures = resultProductIds.stream()
                    .filter(java.util.Objects::nonNull)
                    .map(id -> {
                        try {
                            return UUID.fromString(id);
                        } catch (IllegalArgumentException exception) {
                            return null;
                        }
                    })
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .map(productId -> SearchResultExposure.builder()
                            .tenantId(tenantId)
                            .searchEventId(searchEventId)
                            .productId(productId)
                            .exposedAt(OffsetDateTime.now(ZoneOffset.UTC))
                            .build())
                    .toList();
            if (!exposures.isEmpty()) {
                exposureRepository.saveAll(exposures);
            }
            return searchEventId;
        } catch (DataAccessException exception) {
            log.warn("Could not record search analytics for tenant {}", tenantId, exception);
            return null;
        }
    }

    @Transactional
    public void recordClick(UUID tenantId, UUID searchEventId, UUID productId) {
        repository.findByIdAndTenantId(searchEventId, tenantId)
                .orElseThrow(() -> new InvalidCatalogInputException("Search event is unavailable for this tenant"));
        if (!exposureRepository.existsByTenantIdAndSearchEventIdAndProductId(tenantId, searchEventId, productId)) {
            throw new InvalidCatalogInputException("Product was not returned in this search result");
        }
        clickRepository.insertClickIfAbsent(
                UUID.randomUUID(), tenantId, searchEventId, productId, OffsetDateTime.now(ZoneOffset.UTC));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAnalytics(UUID tenantId) {
        OffsetDateTime since = OffsetDateTime.now(ZoneOffset.UTC).minusDays(7);
        List<SearchAnalyticsProjection> summaries = repository.findTopAnalyticsByTenantSince(
                tenantId, since, PageRequest.of(0, TOP_QUERY_LIMIT));
        List<String> queryTexts = summaries.stream().map(SearchAnalyticsProjection::getQuery).toList();
        Map<String, Long> clickedSearches = queryTexts.isEmpty()
                ? Map.of()
                : clickRepository.findClickAnalyticsByTenantSinceAndQueries(tenantId, since, queryTexts).stream()
                        .collect(java.util.stream.Collectors.toMap(
                                SearchClickAnalyticsProjection::getQuery,
                                row -> row.getClickedSearches() == null ? 0L : row.getClickedSearches()));
        List<Map<String, Object>> rows = new ArrayList<>(summaries.size());
        for (SearchAnalyticsProjection summary : summaries) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("query", summary.getQuery());
            row.put("hits", summary.getHits());
            row.put("results", summary.getResults());
            row.put("zeroResultHits", summary.getZeroResultHits());
            long clicks = clickedSearches.getOrDefault(summary.getQuery(), 0L);
            double ctr = summary.getHits() == 0 ? 0.0 : (double) clicks / summary.getHits() * 100.0;
            row.put("ctr", Math.round(ctr * 10.0) / 10.0);
            rows.add(row);
        }
        return rows;
    }

    @Scheduled(fixedDelayString = "${bizledger.search.analytics.cleanup-interval-ms:60000}")
    @Transactional
    public void cleanupExpiredSearchEvents() {
        if (retentionDays < 7) {
            log.error("Search analytics retention must be at least seven days; cleanup skipped");
            return;
        }
        int deleted = repository.deleteOldestBatchBefore(
                OffsetDateTime.now(ZoneOffset.UTC).minusDays(retentionDays));
        if (deleted > 0) {
            log.info("Removed {} expired search events and their click/exposure records", deleted);
        }
    }

    private String normalize(String query) {
        String normalized = query.trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
        return normalized.length() <= QUERY_MAX_LENGTH
                ? normalized
                : normalized.substring(0, QUERY_MAX_LENGTH);
    }
}
