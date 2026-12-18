-- Owner: iam-identity-service / iam_identity
-- SPEC §2.2 & §10.3: Decouple user-department-position assignments into N:M table iam_user_department
-- (Expand-Contract Phase 1: create table + idempotent backfill from iam_user scalar mirror columns).

CREATE TABLE `iam_user_department` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '任职关系ID（雪花算法）',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID（分片键，与 iam_user 同分片落位）',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑关联 iam_user.id）',
    `department_id` BIGINT UNSIGNED NOT NULL COMMENT '部门ID（逻辑引用 iam_organization.id，禁止跨库物理外键）',
    `position_id` BIGINT UNSIGNED NULL COMMENT '该部门下担任的岗位ID（逻辑引用 iam_position.id，可空）',
    `position_key` BIGINT UNSIGNED GENERATED ALWAYS AS (IFNULL(`position_id`, 0)) STORED COMMENT '唯一键归一化列（NULL 映射为 0，因正整数 ID 恒 > 0 永不冲突）',
    `assignment_type` VARCHAR(32) NOT NULL DEFAULT 'PRIMARY' COMMENT 'PRIMARY(主部门), SECONDARY(兼职/兼岗), TEMPORARY(限时借调)',
    `is_primary` TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '是否主部门任职：1=是，0=否',
    `primary_slot` TINYINT UNSIGNED NULL COMMENT '主部门并发互斥槽位：生效主任职为 1，其余为 NULL',
    `active_slot` TINYINT UNSIGNED NULL COMMENT '生效唯一槽位：ACTIVE 为 1，REVOKED/EXPIRED 为 NULL',
    `reporting_manager_id` BIGINT UNSIGNED NULL COMMENT '该任职线直属汇报人用户ID（矩阵式虚实线汇报，可空）',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序权重（主部门优先）',
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, REVOKED, EXPIRED',
    `effective_from` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '任职生效时间（UTC）',
    `effective_to` DATETIME(3) NULL COMMENT '任职截止时间（UTC，NULL 表示长期，TEMPORARY 必填）',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_dept_primary` (`tenant_id`, `user_id`, `primary_slot`),
    UNIQUE KEY `uk_user_dept_pos_active` (`tenant_id`, `user_id`, `department_id`, `position_key`, `active_slot`),
    KEY `idx_user_dept_user` (`tenant_id`, `user_id`, `status`, `is_primary`, `sort_order`),
    KEY `idx_user_dept_department` (`tenant_id`, `department_id`, `status`, `effective_to`),
    KEY `idx_user_dept_position` (`tenant_id`, `position_id`, `status`, `effective_to`),
    CONSTRAINT `ck_user_dept_type` CHECK (`assignment_type` IN ('PRIMARY','SECONDARY','TEMPORARY')),
    CONSTRAINT `ck_user_dept_status` CHECK (`status` IN ('ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT `ck_user_dept_primary_flag` CHECK (`is_primary` IN (0, 1)),
    CONSTRAINT `ck_user_dept_primary_consistency` CHECK (
        (`is_primary` = 1 AND `assignment_type` = 'PRIMARY')
        OR (`is_primary` = 0 AND `assignment_type` IN ('SECONDARY','TEMPORARY'))
    ),
    CONSTRAINT `ck_user_dept_primary_slot` CHECK (
        (`status` = 'ACTIVE' AND `is_primary` = 1 AND `primary_slot` = 1)
        OR (`primary_slot` IS NULL AND NOT (`status` = 'ACTIVE' AND `is_primary` = 1))
    ),
    CONSTRAINT `ck_user_dept_active_slot` CHECK (
        (`status` = 'ACTIVE' AND `active_slot` = 1)
        OR (`status` IN ('REVOKED','EXPIRED') AND `active_slot` IS NULL)
    ),
    CONSTRAINT `ck_user_dept_temp_expiry` CHECK (`assignment_type` <> 'TEMPORARY' OR `effective_to` IS NOT NULL),
    CONSTRAINT `ck_user_dept_time` CHECK (`effective_to` IS NULL OR `effective_to` > `effective_from`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户部门岗位多维任职关系表';

-- Idempotent Phase-1 backfill: migrate existing scalar iam_user.(department_id, position_id)
-- into PRIMARY assignments in iam_user_department.
INSERT IGNORE INTO `iam_user_department` (
    `id`,
    `tenant_id`,
    `user_id`,
    `department_id`,
    `position_id`,
    `assignment_type`,
    `is_primary`,
    `primary_slot`,
    `active_slot`,
    `reporting_manager_id`,
    `sort_order`,
    `status`,
    `effective_from`,
    `effective_to`,
    `version`,
    `created_at`,
    `updated_at`
)
SELECT
    u.`id`,
    u.`tenant_id`,
    u.`id`,
    u.`department_id`,
    u.`position_id`,
    'PRIMARY',
    1,
    1,
    1,
    NULL,
    0,
    'ACTIVE',
    COALESCE(u.`created_at`, CURRENT_TIMESTAMP(3)),
    NULL,
    0,
    COALESCE(u.`created_at`, CURRENT_TIMESTAMP(3)),
    COALESCE(u.`updated_at`, CURRENT_TIMESTAMP(3))
FROM `iam_user` u
WHERE u.`department_id` IS NOT NULL
  AND u.`delete_marker` = 0;
