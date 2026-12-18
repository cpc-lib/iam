-- Cross-schema read views for RBAC and TeamRole authorization decision joins in multi-schema deployments.
-- Conditional on target schema tables existing so isolated single-schema FlywayMigrationIT still passes.
DROP PROCEDURE IF EXISTS iam_authz_create_cross_schema_views;

DELIMITER $$
CREATE PROCEDURE iam_authz_create_cross_schema_views()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = 'iam_identity' AND TABLE_NAME = 'iam_role'
    ) THEN
        CREATE OR REPLACE VIEW iam_role AS SELECT * FROM iam_identity.iam_role;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = 'iam_identity' AND TABLE_NAME = 'iam_user_role'
    ) THEN
        CREATE OR REPLACE VIEW iam_user_role AS SELECT * FROM iam_identity.iam_user_role;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = 'iam_organization' AND TABLE_NAME = 'iam_team_role'
    ) THEN
        CREATE OR REPLACE VIEW iam_team_role AS SELECT * FROM iam_organization.iam_team_role;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
        WHERE TABLE_SCHEMA = 'iam_organization' AND TABLE_NAME = 'iam_team_member_role'
    ) THEN
        CREATE OR REPLACE VIEW iam_team_member_role AS SELECT * FROM iam_organization.iam_team_member_role;
    END IF;
END$$
DELIMITER ;

CALL iam_authz_create_cross_schema_views();
DROP PROCEDURE IF EXISTS iam_authz_create_cross_schema_views;
