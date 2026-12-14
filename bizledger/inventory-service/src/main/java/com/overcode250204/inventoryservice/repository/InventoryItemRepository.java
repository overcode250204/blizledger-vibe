package com.overcode250204.inventoryservice.repository;

import com.overcode250204.inventoryservice.entity.InventoryItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, UUID> {
    Optional<InventoryItem> findByTenantIdAndProductId(UUID tenantId, UUID productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.tenantId = :tenantId and i.productId = :productId")
    Optional<InventoryItem> findByTenantIdAndProductIdForUpdate(
            @Param("tenantId") UUID tenantId,
            @Param("productId") UUID productId);

    Optional<InventoryItem> findByTenantIdAndSku(UUID tenantId, String sku);

    List<InventoryItem> findByTenantId(UUID tenantId);
}
