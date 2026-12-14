ALTER TABLE reporting_event ADD COLUMN reference_no VARCHAR(128);

CREATE TABLE bank_feed_transaction (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    provider_code VARCHAR(64) NOT NULL,
    bank_transaction_id VARCHAR(128) NOT NULL,
    payment_reference VARCHAR(128),
    amount NUMERIC(19, 4) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('MATCHED', 'UNMATCHED', 'MISMATCH')),
    matched_payment_event_id VARCHAR(100),
    imported_at TIMESTAMPTZ NOT NULL,
    reconciled_at TIMESTAMPTZ,
    reconciled_by UUID,
    CONSTRAINT uq_bank_feed_transaction UNIQUE (tenant_id, provider_code, bank_transaction_id)
);

CREATE INDEX idx_bank_feed_tenant_status_date
    ON bank_feed_transaction (tenant_id, status, occurred_at DESC);

CREATE TABLE bank_feed_audit (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    provider_code VARCHAR(64) NOT NULL,
    action VARCHAR(32) NOT NULL,
    actor_user_id UUID,
    transaction_id UUID,
    fetched_count INTEGER NOT NULL DEFAULT 0,
    imported_count INTEGER NOT NULL DEFAULT 0,
    duplicate_count INTEGER NOT NULL DEFAULT 0,
    unmatched_count INTEGER NOT NULL DEFAULT 0,
    mismatch_count INTEGER NOT NULL DEFAULT 0,
    cursor_value VARCHAR(512),
    reason VARCHAR(500),
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_bank_feed_audit_tenant_date
    ON bank_feed_audit (tenant_id, occurred_at DESC);
