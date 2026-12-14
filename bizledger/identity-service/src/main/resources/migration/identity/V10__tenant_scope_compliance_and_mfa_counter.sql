ALTER TABLE cdc_subscriptions
    ADD COLUMN tenant_id UUID REFERENCES tenant(id) ON DELETE CASCADE;

CREATE INDEX idx_cdc_subscriptions_tenant
    ON cdc_subscriptions(tenant_id);

ALTER TABLE "user"
    ADD COLUMN mfa_last_used_counter BIGINT;
