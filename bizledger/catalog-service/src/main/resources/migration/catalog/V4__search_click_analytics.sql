CREATE TABLE search_result_exposure (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    search_event_id UUID NOT NULL REFERENCES search_query_event(id) ON DELETE CASCADE,
    product_id UUID NOT NULL,
    exposed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_search_result_exposure_event_product UNIQUE (tenant_id, search_event_id, product_id)
);

CREATE INDEX idx_search_exposure_event_tenant
    ON search_result_exposure (tenant_id, search_event_id);

CREATE TABLE search_click_event (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    search_event_id UUID NOT NULL REFERENCES search_query_event(id) ON DELETE CASCADE,
    product_id UUID NOT NULL,
    clicked_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_search_click_event_product UNIQUE (tenant_id, search_event_id, product_id)
);

CREATE INDEX idx_search_click_tenant_date
    ON search_click_event (tenant_id, clicked_at);
