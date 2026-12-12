-- DEF-115: Hot query indexes for active team member lists, organization tree/children queries, and positions.
CREATE INDEX idx_team_member_active_list ON iam_team_member (tenant_id, team_id, membership_status, active_slot, joined_at, id);
CREATE INDEX idx_org_tenant_del_depth ON iam_organization (tenant_id, delete_marker, depth, org_code);
CREATE INDEX idx_org_tenant_parent_del ON iam_organization (tenant_id, parent_id, delete_marker);
CREATE INDEX idx_position_tenant_del_status ON iam_position (tenant_id, delete_marker, status, sort_order);
