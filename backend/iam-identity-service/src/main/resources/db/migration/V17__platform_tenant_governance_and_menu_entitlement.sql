-- SPEC 48 (§16.3.1): Platform super admin tenant governance, menu catalog, packages, and tenant menu entitlement.

CREATE TABLE iam_platform_menu (
    id                    BIGINT UNSIGNED NOT NULL,
    parent_id             BIGINT UNSIGNED NULL,
    menu_key              VARCHAR(64) NOT NULL,
    menu_type             VARCHAR(16) NOT NULL COMMENT 'DIRECTORY | MENU | BUTTON',
    menu_scope            VARCHAR(32) NOT NULL COMMENT 'PLATFORM_ONLY | TENANT_ASSIGNABLE | COMMON',
    title                 VARCHAR(128) NOT NULL,
    path                  VARCHAR(256) NULL,
    component             VARCHAR(128) NULL,
    icon                  VARCHAR(64) NULL,
    sort_order            INT NOT NULL DEFAULT 0,
    permission_code       VARCHAR(64) NULL,
    permission_codes_json JSON NULL,
    status                VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    visible               TINYINT UNSIGNED NOT NULL DEFAULT 1,
    delete_marker         BIGINT UNSIGNED NOT NULL DEFAULT 0,
    version               BIGINT UNSIGNED NOT NULL DEFAULT 0,
    created_at            DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at            DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_platform_menu_key (menu_key, delete_marker),
    KEY idx_platform_menu_parent (parent_id, sort_order),
    KEY idx_platform_menu_scope_status (menu_scope, status),
    CONSTRAINT ck_platform_menu_type CHECK (menu_type IN ('DIRECTORY', 'MENU', 'BUTTON')),
    CONSTRAINT ck_platform_menu_scope CHECK (menu_scope IN ('PLATFORM_ONLY', 'TENANT_ASSIGNABLE', 'COMMON')),
    CONSTRAINT ck_platform_menu_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_tenant_package (
    id                        BIGINT UNSIGNED NOT NULL,
    package_code              VARCHAR(64) NOT NULL,
    package_name              VARCHAR(128) NOT NULL,
    description               VARCHAR(500) NULL,
    default_max_users         INT UNSIGNED NOT NULL DEFAULT 50,
    default_max_storage_bytes BIGINT UNSIGNED NOT NULL DEFAULT 10737418240,
    status                    VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    delete_marker             BIGINT UNSIGNED NOT NULL DEFAULT 0,
    version                   BIGINT UNSIGNED NOT NULL DEFAULT 0,
    created_at                DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at                DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_package_code (package_code, delete_marker),
    KEY idx_tenant_package_status (status, id),
    CONSTRAINT ck_tenant_package_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_tenant_package_menu (
    id               BIGINT UNSIGNED NOT NULL,
    package_id       BIGINT UNSIGNED NOT NULL,
    platform_menu_id BIGINT UNSIGNED NOT NULL,
    created_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_package_platform_menu (package_id, platform_menu_id),
    KEY idx_package_menu_platform (platform_menu_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_tenant_menu_entitlement (
    id               BIGINT UNSIGNED NOT NULL,
    tenant_id        BIGINT UNSIGNED NOT NULL,
    platform_menu_id BIGINT UNSIGNED NOT NULL,
    menu_key         VARCHAR(64) NOT NULL,
    source_type      VARCHAR(32) NOT NULL COMMENT 'PACKAGE | DIRECT_GRANT',
    granted_by       BIGINT UNSIGNED NOT NULL,
    granted_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    version          BIGINT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_entitlement_menu (tenant_id, platform_menu_id),
    UNIQUE KEY uk_tenant_entitlement_key (tenant_id, menu_key),
    KEY idx_tenant_entitlement_lookup (tenant_id, source_type),
    CONSTRAINT ck_tenant_entitlement_source CHECK (source_type IN ('PACKAGE', 'DIRECT_GRANT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE iam_tenant
    ADD COLUMN package_id           BIGINT UNSIGNED NULL AFTER status,
    ADD COLUMN entitlement_mode     VARCHAR(32) NOT NULL DEFAULT 'PACKAGE' AFTER package_id,
    ADD COLUMN entitlement_version  BIGINT UNSIGNED NOT NULL DEFAULT 0 AFTER entitlement_mode,
    ADD COLUMN expire_at            DATETIME(3) NULL AFTER entitlement_version,
    ADD COLUMN max_users            INT UNSIGNED NOT NULL DEFAULT 50 AFTER expire_at,
    ADD COLUMN max_storage_bytes    BIGINT UNSIGNED NOT NULL DEFAULT 10737418240 AFTER max_users,
    ADD COLUMN contact_name         VARCHAR(128) NULL AFTER max_storage_bytes,
    ADD COLUMN contact_email        VARCHAR(320) NULL AFTER contact_name,
    ADD COLUMN contact_phone        VARCHAR(32) NULL AFTER contact_email,
    ADD COLUMN remark               VARCHAR(500) NULL AFTER contact_phone,
    ADD CONSTRAINT ck_tenant_entitlement_mode CHECK (entitlement_mode IN ('PACKAGE', 'CUSTOM')),
    ADD KEY idx_tenant_package (package_id, status),
    ADD KEY idx_tenant_expire (status, expire_at);

ALTER TABLE iam_menu
    ADD COLUMN platform_menu_id BIGINT UNSIGNED NULL AFTER tenant_id,
    ADD COLUMN origin_type      VARCHAR(32) NOT NULL DEFAULT 'PLATFORM_SYNCED' AFTER platform_menu_id,
    ADD CONSTRAINT ck_menu_origin_type CHECK (origin_type IN ('PLATFORM_SYNCED', 'TENANT_CUSTOM')),
    ADD UNIQUE KEY uk_menu_tenant_platform (tenant_id, platform_menu_id, delete_marker);

-- Idempotent seed: initialize iam_platform_menu from existing root tenant (10001) menu tree.
INSERT IGNORE INTO iam_platform_menu (
    id, parent_id, menu_key, menu_type, menu_scope, title, path, component, icon,
    sort_order, permission_code, status, visible, delete_marker, version, created_at, updated_at)
SELECT
    m.id,
    m.parent_id,
    m.menu_key,
    CASE WHEN m.path IS NULL OR m.path = '' THEN 'DIRECTORY' ELSE 'MENU' END,
    CASE
        WHEN m.menu_key IN ('tenant-management', 'tenant-bootstrap', 'system-tenants', 'system-tenant-bootstrap',
                            'system-jobs', 'jobs', 'outbox-events', 'system-outbox-events', 'mq-dead-letters', 'system-dead-letters')
            THEN 'PLATFORM_ONLY'
        WHEN m.menu_key = 'dashboard' THEN 'COMMON'
        ELSE 'TENANT_ASSIGNABLE'
    END,
    m.title,
    m.path,
    m.component,
    m.icon,
    m.sort_order,
    m.permission_code,
    m.status,
    m.visible,
    0,
    0,
    m.created_at,
    m.updated_at
FROM iam_menu m
WHERE m.tenant_id = 10001
  AND m.delete_marker = 0;

-- Seed two default packages: STANDARD and ENTERPRISE.
INSERT IGNORE INTO iam_tenant_package (
    id, package_code, package_name, description, default_max_users, default_max_storage_bytes,
    status, delete_marker, version, created_at, updated_at)
VALUES
    (900010001, 'STANDARD', '标准版套餐', '包含工作台、身份管理、组织架构、基础权限与审计日志', 100, 21474836480, 'ACTIVE', 0, 0, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3)),
    (900010002, 'ENTERPRISE', '企业版套餐', '包含全部租户可分配功能模块（含审批流、ABAC、SoD、文件与资源分享）', 1000, 107374182400, 'ACTIVE', 0, 0, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3));

INSERT IGNORE INTO iam_tenant_package_menu (id, package_id, platform_menu_id, created_at)
SELECT
    910000000 + MOD(pm.id, 10000000),
    900010002,
    pm.id,
    CURRENT_TIMESTAMP(3)
FROM iam_platform_menu pm
WHERE pm.menu_scope IN ('TENANT_ASSIGNABLE', 'COMMON')
  AND pm.status = 'ACTIVE'
  AND pm.delete_marker = 0;
