package com.overcode250204.identityservice.repository;

import com.overcode250204.identityservice.entity.ApiKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {
    List<ApiKey> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<ApiKey> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<ApiKey> findByKeyHash(String keyHash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("update ApiKey apiKey set apiKey.revokedAt = :revokedAt " +
            "where apiKey.tenantId = :tenantId and apiKey.userId = :userId and apiKey.revokedAt is null")
    int revokeActiveForUser(
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId,
            @Param("revokedAt") java.time.OffsetDateTime revokedAt);
}
