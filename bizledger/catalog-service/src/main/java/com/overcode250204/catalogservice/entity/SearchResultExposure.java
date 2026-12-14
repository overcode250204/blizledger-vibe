package com.overcode250204.catalogservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "search_result_exposure", uniqueConstraints = @UniqueConstraint(
        name = "uq_search_result_exposure_event_product",
        columnNames = {"tenant_id", "search_event_id", "product_id"}))
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchResultExposure {
    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "search_event_id", nullable = false)
    private UUID searchEventId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "exposed_at", nullable = false)
    private OffsetDateTime exposedAt;

    @PrePersist
    void prePersist() {
        if (id == null) id = UUID.randomUUID();
        if (exposedAt == null) exposedAt = OffsetDateTime.now();
    }
}
