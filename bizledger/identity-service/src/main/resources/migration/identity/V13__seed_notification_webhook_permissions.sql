INSERT INTO permission (id, code, description) VALUES
    ('00000000-0000-0000-0000-000000000025', 'notification:read', 'Read tenant notifications'),
    ('00000000-0000-0000-0000-000000000026', 'notification:write', 'Update tenant notification read state'),
    ('00000000-0000-0000-0000-000000000027', 'webhook:read', 'Read tenant webhook subscriptions and delivery history'),
    ('00000000-0000-0000-0000-000000000028', 'webhook:manage', 'Create, test and disable tenant webhooks')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT role_entry.id, permission_entry.id
FROM role role_entry
CROSS JOIN permission permission_entry
WHERE LOWER(role_entry.code) IN ('owner', 'role_owner')
  AND permission_entry.code IN (
      'notification:read', 'notification:write', 'webhook:read', 'webhook:manage'
  )
ON CONFLICT (role_id, permission_id) DO NOTHING;
