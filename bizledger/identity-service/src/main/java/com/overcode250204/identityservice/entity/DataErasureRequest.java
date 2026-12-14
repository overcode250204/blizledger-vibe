package com.overcode250204.identityservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "data_erasure_request")
@Getter
@Setter
@NoArgsConstructor
public class DataErasureRequest {
    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "subject_id", nullable = false)
    private UUID subjectId;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "processed_services", nullable = false, columnDefinition = "TEXT")
    private String processedServices;

    @Column(name = "pending_services", nullable = false, columnDefinition = "TEXT")
    private String pendingServices;

    @Column(name = "anonymized_fields", nullable = false, columnDefinition = "TEXT")
    private String anonymizedFields;

    @Column(name = "retained_fields", nullable = false, columnDefinition = "TEXT")
    private String retainedFields;

    @Column(name = "api_keys_revoked", nullable = false)
    private int apiKeysRevoked;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "requested_at", nullable = false)
    private OffsetDateTime requestedAt;

    @Column(name = "identity_processed_at", nullable = false)
    private OffsetDateTime identityProcessedAt;
}
