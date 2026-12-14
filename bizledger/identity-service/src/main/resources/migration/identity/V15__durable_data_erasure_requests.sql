CREATE TABLE data_erasure_request (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    subject_id UUID NOT NULL,
    requested_by UUID NOT NULL,
    status VARCHAR(32) NOT NULL,
    processed_services TEXT NOT NULL,
    pending_services TEXT NOT NULL,
    anonymized_fields TEXT NOT NULL,
    retained_fields TEXT NOT NULL,
    api_keys_revoked INTEGER NOT NULL,
    reason TEXT NOT NULL,
    requested_at TIMESTAMPTZ NOT NULL,
    identity_processed_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_data_erasure_request_tenant_id
    ON data_erasure_request(tenant_id, id);

CREATE INDEX idx_data_erasure_request_tenant_subject_requested
    ON data_erasure_request(tenant_id, subject_id, requested_at DESC);
