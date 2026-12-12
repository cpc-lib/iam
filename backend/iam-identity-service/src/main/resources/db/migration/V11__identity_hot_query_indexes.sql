-- Owner: iam-identity-service / iam_identity
-- DEF-116: Hot-path indexes for navigation menus, user listings, approvals, SoD policies, and menu-role cleanup.

ALTER TABLE iam_menu
    ADD INDEX idx_menu_nav_active (tenant_id, delete_marker, status, publish_status, sort_order, id);

ALTER TABLE iam_user
    ADD INDEX idx_user_tenant_del_id (tenant_id, delete_marker, id);

ALTER TABLE iam_permission_approval_request
    ADD INDEX idx_approval_tenant_created (tenant_id, created_at, id);

ALTER TABLE iam_sod_policy
    ADD INDEX idx_sod_tenant_created (tenant_id, created_at, id);

ALTER TABLE iam_role_menu
    ADD INDEX idx_role_menu_tenant_menu (tenant_id, menu_id);
