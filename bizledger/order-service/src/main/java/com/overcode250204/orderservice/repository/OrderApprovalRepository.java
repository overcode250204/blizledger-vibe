package com.overcode250204.orderservice.repository;

import com.overcode250204.orderservice.entity.OrderApproval;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderApprovalRepository extends JpaRepository<OrderApproval, UUID> {
    boolean existsByOrderIdAndApproverUserId(UUID orderId, UUID approverUserId);
    List<OrderApproval> findByOrderIdOrderByApprovalLevelAsc(UUID orderId);
}
