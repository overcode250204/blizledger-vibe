INSERT INTO permission (id, code, description)
VALUES ('00000000-0000-0000-0000-000000000021', 'role:permissions:write', 'Manage role permission mappings')
ON CONFLICT (code) DO NOTHING;
