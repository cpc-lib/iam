-- Owner: iam-identity-service / iam_identity
-- V9: Seed Flowable BPMN Workflow Designer Menu & Role-Menu Grants

INSERT INTO iam_menu (id, tenant_id, parent_id, menu_key, title, path, icon, sort_order, status, publish_status, permission_code, component, visible, delete_marker, version) VALUES
(20205, 20001, 20200, 'workflow-models', '审批流程配置', '/workflow/models', 'PartitionOutlined', 5, 'ACTIVE', 'PUBLISHED', 'workflow:model:list', 'workflow/WorkflowModelsPage', 1, 0, 1),
(10205, 10001, 10200, 'workflow-models', '审批流程配置', '/workflow/models', 'PartitionOutlined', 5, 'ACTIVE', 'PUBLISHED', 'workflow:model:list', 'workflow/WorkflowModelsPage', 1, 0, 1)
ON DUPLICATE KEY UPDATE title = VALUES(title), path = VALUES(path), icon = VALUES(icon), sort_order = VALUES(sort_order), status = VALUES(status), publish_status = VALUES(publish_status);

INSERT INTO iam_role_menu (id, tenant_id, role_id, menu_id) VALUES
(200199, 20001, 2001, 20205)
ON DUPLICATE KEY UPDATE menu_id = VALUES(menu_id);
