-- Owner: iam-identity-service / iam_identity
-- V13: Seed the Outbox dead-event replay console menu (人工重投入口).

INSERT INTO iam_menu (id, tenant_id, parent_id, menu_key, title, path, icon, sort_order, status, publish_status, permission_code, component, visible, delete_marker, version) VALUES
(21200, 20001, NULL, 'outbox-events', 'Outbox 死信重投', '/system/outbox-events', 'audit', 14, 'ACTIVE', 'PUBLISHED', 'outbox-event:read', 'system/OutboxEventsPage', 1, 0, 1),
(11400, 10001, NULL, 'outbox-events', 'Outbox 死信重投', '/system/outbox-events', 'audit', 14, 'ACTIVE', 'PUBLISHED', 'outbox-event:read', 'system/OutboxEventsPage', 1, 0, 1)
ON DUPLICATE KEY UPDATE title = VALUES(title), path = VALUES(path), icon = VALUES(icon), sort_order = VALUES(sort_order), status = VALUES(status), publish_status = VALUES(publish_status);

-- Role 2001 (TENANT_ADMIN of tenant 20001) 默认获得入口；其余角色需显式授予。
INSERT INTO iam_role_menu (id, tenant_id, role_id, menu_id) VALUES
(200125, 20001, 2001, 21200)
ON DUPLICATE KEY UPDATE menu_id = VALUES(menu_id);
