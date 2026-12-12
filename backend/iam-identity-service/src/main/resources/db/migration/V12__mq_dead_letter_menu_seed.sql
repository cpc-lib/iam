-- Owner: iam-identity-service / iam_identity
-- V12: Seed the MQ dead-letter console menu and grant it to the demo TENANT_ADMIN role.

INSERT INTO iam_menu (id, tenant_id, parent_id, menu_key, title, path, icon, sort_order, status, publish_status, permission_code, component, visible, delete_marker, version) VALUES
(21100, 20001, NULL, 'mq-dead-letters', 'MQ 死信管理', '/system/dead-letters', 'audit', 13, 'ACTIVE', 'PUBLISHED', 'mq:dead-letter:list', 'system/DeadLettersPage', 1, 0, 1),
(11300, 10001, NULL, 'mq-dead-letters', 'MQ 死信管理', '/system/dead-letters', 'audit', 13, 'ACTIVE', 'PUBLISHED', 'mq:dead-letter:list', 'system/DeadLettersPage', 1, 0, 1)
ON DUPLICATE KEY UPDATE title = VALUES(title), path = VALUES(path), icon = VALUES(icon), sort_order = VALUES(sort_order), status = VALUES(status), publish_status = VALUES(publish_status);

-- Role 2001 (TENANT_ADMIN of tenant 20001) receives the console by default; every other
-- role must be granted explicitly so dead-letter inspection stays an operator function.
INSERT INTO iam_role_menu (id, tenant_id, role_id, menu_id) VALUES
(200124, 20001, 2001, 21100)
ON DUPLICATE KEY UPDATE menu_id = VALUES(menu_id);
