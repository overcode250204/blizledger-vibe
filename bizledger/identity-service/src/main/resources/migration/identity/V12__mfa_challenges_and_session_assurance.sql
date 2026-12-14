ALTER TABLE refresh_token
    ADD COLUMN mfa_verified BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE "user"
    ADD COLUMN mfa_failed_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN mfa_locked_until TIMESTAMPTZ;

CREATE TABLE mfa_login_challenge (
    id UUID PRIMARY KEY,
    challenge_hash VARCHAR(64) NOT NULL UNIQUE,
    user_id UUID NOT NULL REFERENCES "user"(id) ON DELETE CASCADE,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    consumed_at TIMESTAMPTZ
);

CREATE INDEX idx_mfa_login_challenge_expiry
    ON mfa_login_challenge(expires_at);

CREATE INDEX idx_mfa_login_challenge_user
    ON mfa_login_challenge(user_id, tenant_id);
