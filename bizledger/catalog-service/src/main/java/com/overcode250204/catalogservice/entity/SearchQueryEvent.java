package com.overcode250204.catalogservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "search_query_event", indexes = {
        @Index(name = "idx_search_query_tenant_date", columnList = "tenant_id, searched_at"),
        @Index(name = "idx_search_query_tenant_text_date", columnList = "tenant_id, query_text, searched_at")
})
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchQueryEvent {
    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "query_text", nullable = false, length = 256)
    private String queryText;

    @Column(name = "result_count", nullable = false)
    private int resultCount;

    @Column(name = "searched_at", nullable = false)
    private OffsetDateTime searchedAt;

    @PrePersist
    void prePersist() {
        if (id == null) id = UUID.randomUUID();
        if (searchedAt == null) searchedAt = OffsetDateTime.now();
    }
}
