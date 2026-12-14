ALTER TABLE api_key
    ADD COLUMN key_prefix VARCHAR(20),
    ADD COLUMN revoked_at TIMESTAMPTZ;

-- Old rows could contain the original token. Invalidate them and scrub it before
-- the new hashed-key lifecycle becomes active; owners can issue replacement keys.
UPDATE api_key
SET key_prefix = LEFT(key_hash, 16),
    key_hash = 'legacy-revoked-' || id::text,
    revoked_at = COALESCE(revoked_at, NOW());

ALTER TABLE api_key
    ALTER COLUMN key_prefix SET NOT NULL;
