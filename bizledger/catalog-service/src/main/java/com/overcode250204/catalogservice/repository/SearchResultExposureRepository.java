package com.overcode250204.catalogservice.repository;

import com.overcode250204.catalogservice.entity.SearchResultExposure;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SearchResultExposureRepository extends JpaRepository<SearchResultExposure, UUID> {
    boolean existsByTenantIdAndSearchEventIdAndProductId(UUID tenantId, UUID searchEventId, UUID productId);
}
