CREATE TABLE reporting_event (
    event_id VARCHAR(100) PRIMARY KEY,
    tenant_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    order_id UUID,
    invoice_id UUID,
    amount NUMERIC(19, 4),
    currency VARCHAR(3),
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_reporting_event_tenant_type_time
    ON reporting_event (tenant_id, event_type, occurred_at);
CREATE INDEX idx_reporting_event_tenant_order_time
    ON reporting_event (tenant_id, order_id, occurred_at);
CREATE INDEX idx_reporting_event_tenant_invoice_time
    ON reporting_event (tenant_id, invoice_id, occurred_at);

CREATE TABLE inbox_event (
    event_id VARCHAR(100) PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL
);
