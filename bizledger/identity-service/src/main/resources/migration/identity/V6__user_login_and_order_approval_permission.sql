ALTER TABLE "user" ADD COLUMN last_login_at TIMESTAMPTZ;

INSERT INTO permission (id, code, description)
VALUES ('00000000-0000-0000-0000-000000000020', 'order:approve', 'Approve customer orders')
ON CONFLICT (code) DO NOTHING;
