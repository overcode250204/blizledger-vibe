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
@Table(name = "refresh_token")
@Getter
@Setter
@NoArgsConstructor
public class RefreshToken {
    @Id
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "mfa_verified", nullable = false)
    private boolean mfaVerified;

    public RefreshToken(String tokenHash, UUID familyId, UUID userId, UUID tenantId,
                        OffsetDateTime createdAt, OffsetDateTime expiresAt) {
        this(tokenHash, familyId, userId, tenantId, createdAt, expiresAt, false);
    }

    public RefreshToken(String tokenHash, UUID familyId, UUID userId, UUID tenantId,
                        OffsetDateTime createdAt, OffsetDateTime expiresAt, boolean mfaVerified) {
        this.tokenHash = tokenHash;
        this.familyId = familyId;
        this.userId = userId;
        this.tenantId = tenantId;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.mfaVerified = mfaVerified;
    }
}
