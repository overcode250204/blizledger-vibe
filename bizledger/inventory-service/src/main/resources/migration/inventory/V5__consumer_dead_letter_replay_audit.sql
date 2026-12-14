CREATE TABLE dead_letter_replay_audit (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    actor_id UUID NOT NULL,
    source_topic VARCHAR(255) NOT NULL,
    dead_letter_partition INTEGER NOT NULL CHECK (dead_letter_partition >= 0),
    dead_letter_offset BIGINT NOT NULL CHECK (dead_letter_offset >= 0),
    event_id VARCHAR(128) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('REQUESTED', 'REPLAYED', 'FAILED', 'UNKNOWN')),
    requested_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    published_partition INTEGER,
    published_offset BIGINT,
    failure_type VARCHAR(255)
);

CREATE INDEX idx_dead_letter_replay_audit_tenant_requested
    ON dead_letter_replay_audit (tenant_id, requested_at DESC);
