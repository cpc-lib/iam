-- DEF-172 Phase 1: Tenant Security Policy & Hard Quota Governance
-- Global tables (co-located with iam_tenant on ds0, keyed by tenant_id).

CREATE TABLE IF NOT EXISTS iam_tenant_policy (
    tenant_id BIGINT NOT NULL,
    min_password_length INT NOT NULL DEFAULT 8,
    require_password_complexity TINYINT(1) NOT NULL DEFAULT 1,
    max_login_failures INT NOT NULL DEFAULT 5,
    lockout_minutes INT NOT NULL DEFAULT 15,
    session_ttl_minutes INT NOT NULL DEFAULT 480,
    mfa_required TINYINT(1) NOT NULL DEFAULT 0,
    allowed_ip_cidrs VARCHAR(1024) NULL,
    brand_name VARCHAR(128) NULL,
    brand_logo_url VARCHAR(512) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS iam_tenant_quota (
    tenant_id BIGINT NOT NULL,
    max_users INT NOT NULL DEFAULT 500,
    max_roles INT NOT NULL DEFAULT 100,
    max_storage_bytes BIGINT NOT NULL DEFAULT 10737418240,
    rate_limit_rps INT NOT NULL DEFAULT 100,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
