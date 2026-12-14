CREATE TABLE sso_login_challenges (
    id UUID PRIMARY KEY,
    provider VARCHAR(32) NOT NULL,
    state_hash CHAR(64) NOT NULL UNIQUE,
    nonce_hash CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ
);

CREATE INDEX idx_sso_login_challenges_expiry
    ON sso_login_challenges(expires_at)
    WHERE consumed_at IS NULL;
