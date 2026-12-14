INSERT INTO permission (id, code, description) VALUES
    ('00000000-0000-0000-0000-000000000022', 'reports:read', 'Read tenant reporting dashboard'),
    ('00000000-0000-0000-0000-000000000023', 'reports:export', 'Export tenant revenue reports'),
    ('00000000-0000-0000-0000-000000000024', 'jobs:trigger', 'Trigger tenant reconciliation jobs')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT role_entry.id, permission_entry.id
FROM role role_entry
CROSS JOIN permission permission_entry
WHERE role_entry.code = 'OWNER'
  AND permission_entry.code IN ('reports:read', 'reports:export', 'jobs:trigger')
ON CONFLICT (role_id, permission_id) DO NOTHING;
