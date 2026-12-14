package com.overcode250204.catalogservice.repository;

import com.overcode250204.catalogservice.entity.SearchQueryEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SearchQueryEventRepository extends JpaRepository<SearchQueryEvent, UUID> {
    Optional<SearchQueryEvent> findByIdAndTenantId(UUID id, UUID tenantId);

    @Modifying
    @Query(value = """
            DELETE FROM search_query_event
            WHERE id IN (
                SELECT id FROM search_query_event
                WHERE searched_at < :cutoff
                ORDER BY searched_at ASC
                LIMIT 1000
            )
            """, nativeQuery = true)
    int deleteOldestBatchBefore(@Param("cutoff") OffsetDateTime cutoff);

    @Query("""
            select event.queryText as query,
                   count(event.id) as hits,
                   sum(event.resultCount) as results,
                   sum(case when event.resultCount = 0 then 1 else 0 end) as zeroResultHits
            from SearchQueryEvent event
            where event.tenantId = :tenantId and event.searchedAt >= :since
            group by event.queryText
            order by count(event.id) desc, event.queryText asc
            """)
    List<SearchAnalyticsProjection> findTopAnalyticsByTenantSince(
            @Param("tenantId") UUID tenantId,
            @Param("since") OffsetDateTime since,
            Pageable pageable);
}
