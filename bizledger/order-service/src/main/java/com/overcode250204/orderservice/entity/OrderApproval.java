package com.overcode250204.orderservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "order_approvals")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderApproval {
    @Id
    private UUID id;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "approval_level", nullable = false)
    private int approvalLevel;

    @Column(name = "approver_user_id", nullable = false)
    private UUID approverUserId;

    @Column(name = "approver_role", nullable = false, length = 64)
    private String approverRole;

    @Column(name = "approved_at", nullable = false)
    private OffsetDateTime approvedAt;
}
