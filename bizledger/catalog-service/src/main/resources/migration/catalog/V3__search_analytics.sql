CREATE TABLE search_query_event (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    query_text VARCHAR(256) NOT NULL,
    result_count INTEGER NOT NULL CHECK (result_count >= 0),
    searched_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_search_query_tenant_date
    ON search_query_event (tenant_id, searched_at);

CREATE INDEX idx_search_query_tenant_text_date
    ON search_query_event (tenant_id, query_text, searched_at);
