package com.overcode250204.catalogservice.repository;

import com.overcode250204.catalogservice.entity.SearchClickEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface SearchClickEventRepository extends JpaRepository<SearchClickEvent, UUID> {
    @Modifying
    @Query(value = """
            INSERT INTO search_click_event (id, tenant_id, search_event_id, product_id, clicked_at)
            VALUES (:id, :tenantId, :searchEventId, :productId, :clickedAt)
            ON CONFLICT (tenant_id, search_event_id, product_id) DO NOTHING
            """, nativeQuery = true)
    int insertClickIfAbsent(
            @Param("id") UUID id,
            @Param("tenantId") UUID tenantId,
            @Param("searchEventId") UUID searchEventId,
            @Param("productId") UUID productId,
            @Param("clickedAt") OffsetDateTime clickedAt);

    @Query("""
            select event.queryText as query, count(distinct click.searchEventId) as clickedSearches
            from SearchClickEvent click, SearchQueryEvent event
            where click.tenantId = :tenantId
              and event.tenantId = :tenantId
              and event.id = click.searchEventId
              and click.clickedAt >= :since
              and event.searchedAt >= :since
              and event.queryText in :queries
            group by event.queryText
            """)
    List<SearchClickAnalyticsProjection> findClickAnalyticsByTenantSinceAndQueries(
            @Param("tenantId") UUID tenantId,
            @Param("since") OffsetDateTime since,
            @Param("queries") List<String> queries);
}
