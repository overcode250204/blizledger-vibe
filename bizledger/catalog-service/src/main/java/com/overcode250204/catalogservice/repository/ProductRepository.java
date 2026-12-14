package com.overcode250204.catalogservice.repository;

import com.overcode250204.catalogservice.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductRepository extends JpaRepository<Product, UUID> {

    Page<Product> findByTenantIdAndActive(UUID tenantId, boolean active, Pageable pageable);

    List<Product> findByTenantIdAndActive(UUID tenantId, boolean active);

    List<Product> findByTenantId(UUID tenantId);

    Page<Product> findByTenantId(UUID tenantId, Pageable pageable);

    List<Product> findTop500ByTenantIdOrderByIdAsc(UUID tenantId);

    List<Product> findTop500ByTenantIdAndIdGreaterThanOrderByIdAsc(UUID tenantId, UUID afterId);

    long countByTenantId(UUID tenantId);

    @Query("SELECT p.id FROM Product p WHERE p.tenantId = :tenantId AND p.id IN :ids")
    List<UUID> findIdsByTenantIdAndIdsIn(@Param("tenantId") UUID tenantId, @Param("ids") List<UUID> ids);

    @Query("""
            SELECT p.name FROM Product p
            WHERE p.tenantId = :tenantId AND p.active = true
              AND (LOWER(p.name) LIKE LOWER(CONCAT(:prefix, '%'))
                   OR LOWER(p.sku) LIKE LOWER(CONCAT(:prefix, '%')))
            ORDER BY p.name ASC
            """)
    List<String> findAutocompleteSuggestions(
            @Param("tenantId") UUID tenantId, @Param("prefix") String prefix, Pageable pageable);

    List<Product> findTop5ByTenantIdAndCategoryIdAndActiveTrueAndIdNotOrderByUpdatedAtDesc(
            UUID tenantId, UUID categoryId, UUID productId);

    List<Product> findTop5ByTenantIdAndActiveTrueAndIdNotOrderByUpdatedAtDesc(UUID tenantId, UUID productId);

    Optional<Product> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByTenantIdAndSku(UUID tenantId, String sku);

    boolean existsByTenantIdAndSkuAndIdNot(UUID tenantId, String sku, UUID id);

    @Query("SELECT p FROM Product p WHERE p.tenantId = :tenantId AND p.categoryId = :categoryId AND p.active = true")
    Page<Product> findActiveByCategoryAndTenant(@Param("tenantId") UUID tenantId,
                                                @Param("categoryId") UUID categoryId,
                                                Pageable pageable);
}
