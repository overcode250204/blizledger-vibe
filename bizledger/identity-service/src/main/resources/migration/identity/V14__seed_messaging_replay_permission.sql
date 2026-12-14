INSERT INTO permission (id, code, description)
VALUES ('00000000-0000-0000-0000-000000000029', 'messaging:replay', 'Inspect and replay tenant-scoped failed events')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT role_entry.id, permission_entry.id
FROM role role_entry
CROSS JOIN permission permission_entry
WHERE LOWER(role_entry.code) IN ('owner', 'role_owner', 'admin', 'role_admin')
  AND permission_entry.code = 'messaging:replay'
ON CONFLICT (role_id, permission_id) DO NOTHING;
