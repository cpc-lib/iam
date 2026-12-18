-- DEF-168: Build the local login identity projection.
-- The INSERT ... SELECT below is the final cross-schema operation. Once this
-- migration completes, iam-auth-service never reads iam_identity at runtime.
CREATE TABLE iam_auth_login_identity (
    id                  BIGINT UNSIGNED NOT NULL,
    tenant_id           BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT UNSIGNED NOT NULL,
    tenant_code         VARCHAR(64) NOT NULL,
    identity_type       VARCHAR(32) NOT NULL,
    identity_key        VARBINARY(64) NOT NULL,
    user_status         VARCHAR(32) NOT NULL,
    tenant_status       VARCHAR(32) NOT NULL,
    identity_status     VARCHAR(32) NOT NULL,
    delete_marker       BIGINT UNSIGNED NOT NULL DEFAULT 0,
    version             BIGINT UNSIGNED NOT NULL DEFAULT 0,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_login_identity (tenant_code, identity_type, identity_key, delete_marker),
    KEY idx_login_user (tenant_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- One-time full backfill, including historically deleted rows, so the local
-- projection has the same delete-marker-based uniqueness semantics as the source.
INSERT INTO iam_auth_login_identity (
    id, tenant_id, user_id, tenant_code, identity_type, identity_key,
    user_status, tenant_status, identity_status, delete_marker,
    version, created_at, updated_at)
SELECT ui.id, t.id, u.id, t.tenant_code, ui.identity_type, ui.identity_key,
       u.status, t.status, ui.status, ui.delete_marker,
       0, NOW(3), NOW(3)
FROM iam_identity.iam_user_identity ui
JOIN iam_identity.iam_user u
  ON u.tenant_id = ui.tenant_id AND u.id = ui.user_id
JOIN iam_identity.iam_tenant t ON t.id = ui.tenant_id;

DROP VIEW IF EXISTS iam_tenant;
DROP VIEW IF EXISTS iam_user;
DROP VIEW IF EXISTS iam_user_identity;
