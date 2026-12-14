ALTER TABLE stock_reservation
    ADD COLUMN expires_at TIMESTAMPTZ;

CREATE INDEX idx_stock_reservation_expiration
    ON stock_reservation(status, expires_at)
    WHERE expires_at IS NOT NULL;
