ALTER TABLE outbox_events RENAME TO outbox_event;
ALTER TABLE inbox_events RENAME TO inbox_event;

ALTER TABLE outbox_event
    ADD COLUMN next_attempt_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN last_error VARCHAR(1000);

ALTER TABLE orders
    ADD COLUMN created_by UUID,
    ADD COLUMN approval_level INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN required_approvals INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN required_approval_roles VARCHAR(512) NOT NULL DEFAULT 'MANAGER',
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE order_status_history
    ADD COLUMN changed_by UUID;

CREATE TABLE order_approvals (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    approval_level INTEGER NOT NULL,
    approver_user_id UUID NOT NULL,
    approver_role VARCHAR(64) NOT NULL,
    approved_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_order_approval_level UNIQUE (order_id, approval_level),
    CONSTRAINT uq_order_approval_actor UNIQUE (order_id, approver_user_id)
);

CREATE INDEX idx_order_approvals_order ON order_approvals(order_id, approval_level);
