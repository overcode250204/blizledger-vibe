package com.overcode250204.paymentservice.repository;

import com.overcode250204.paymentservice.entity.Subscription;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
    List<Subscription> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select subscription from Subscription subscription "
            + "where subscription.id = :subscriptionId and subscription.tenantId = :tenantId")
    Optional<Subscription> findByIdAndTenantIdForUpdate(
            @Param("subscriptionId") UUID subscriptionId,
            @Param("tenantId") UUID tenantId);
}
