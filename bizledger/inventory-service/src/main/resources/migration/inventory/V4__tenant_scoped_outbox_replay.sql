ALTER TABLE outbox_event ADD COLUMN tenant_id UUID;
ALTER TABLE outbox_event ADD COLUMN replay_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE outbox_event ADD COLUMN last_replayed_at TIMESTAMPTZ;
ALTER TABLE outbox_event ADD COLUMN last_replayed_by UUID;

UPDATE outbox_event
SET tenant_id = substring(payload from '"tenantId"[[:space:]]*:[[:space:]]*"([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})"')::UUID
WHERE payload ~ '"tenantId"[[:space:]]*:[[:space:]]*"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"';

CREATE INDEX idx_inventory_outbox_tenant_status_created
    ON outbox_event (tenant_id, status, created_at DESC);
