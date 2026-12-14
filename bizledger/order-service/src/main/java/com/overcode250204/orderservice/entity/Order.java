package com.overcode250204.orderservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "\"order\"")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Order {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "total_amount", nullable = false, precision = 18, scale = 4)
    private BigDecimal totalAmount;

    @Column(nullable = false, length = 50)
    private String status; // DRAFT, PENDING_APPROVAL, APPROVED, PAID, APPROVAL_FAILED, CANCELLED

    @Column(name = "approval_level", nullable = false)
    private int approvalLevel;

    @Column(name = "required_approvals", nullable = false)
    private int requiredApprovals;

    @Column(name = "required_approval_roles", nullable = false, length = 512)
    private String requiredApprovalRoles;

    @Version
    @Column(nullable = false)
    private long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Builder.Default
    private List<OrderItem> items = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @PrePersist
    void prePersist() {
        if (id == null)
            id = UUID.randomUUID();
        if (currency == null)
            currency = "VND";
        if (requiredApprovals <= 0)
            requiredApprovals = 1;
        if (requiredApprovalRoles == null || requiredApprovalRoles.isBlank())
            requiredApprovalRoles = "MANAGER";
        createdAt = OffsetDateTime.now();
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    public void addItem(OrderItem item) {
        items.add(item);
        item.setOrder(this);
    }
}
