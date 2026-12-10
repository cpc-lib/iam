-- Owner: iam-organization-service / iam_organization
-- Support department leader for hierarchical approval routing

ALTER TABLE iam_organization
    ADD COLUMN leader_user_id BIGINT UNSIGNED NULL AFTER parent_id;

ALTER TABLE iam_organization
    ADD KEY idx_organization_leader (tenant_id, leader_user_id, status);
