package com.overcode250204.identityservice.repository;

import com.overcode250204.identityservice.entity.DataErasureRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface DataErasureRequestRepository extends JpaRepository<DataErasureRequest, UUID> {
    Optional<DataErasureRequest> findByIdAndTenantId(UUID id, UUID tenantId);

    List<DataErasureRequest> findTop50ByTenantIdOrderByRequestedAtDesc(UUID tenantId);
}
