CREATE TABLE search_reindex_job (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    type VARCHAR(16) NOT NULL CHECK (type IN ('full', 'incremental')),
    status VARCHAR(16) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'FAILED', 'COMPLETED')),
    stage VARCHAR(16) NOT NULL CHECK (stage IN ('INDEXING', 'COMPLETED')),
    cursor_product_id UUID,
    expected_count BIGINT NOT NULL DEFAULT 0,
    processed_count BIGINT NOT NULL DEFAULT 0,
    indexed_count BIGINT NOT NULL DEFAULT 0,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(128),
    lease_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);

CREATE INDEX idx_search_reindex_claim
    ON search_reindex_job (status, lease_until, created_at);

CREATE INDEX idx_search_reindex_tenant_created
    ON search_reindex_job (tenant_id, created_at DESC);
