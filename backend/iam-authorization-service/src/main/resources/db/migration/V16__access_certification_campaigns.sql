-- DEF-176 ③: Periodic Access Certification Campaigns (tenant-scoped sharded tables)

CREATE TABLE IF NOT EXISTS iam_access_certification_campaign (
    id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    campaign_name VARCHAR(128) NOT NULL,
    description VARCHAR(500) NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    due_at DATETIME(3) NULL,
    created_by BIGINT NOT NULL,
    closed_by BIGINT NULL,
    closed_at DATETIME(3) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_cert_campaign_tenant (tenant_id, status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS iam_access_certification_item (
    id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    campaign_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    resource_code VARCHAR(128) NOT NULL,
    operation_code VARCHAR(128) NOT NULL,
    decision VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    reviewer_id BIGINT NULL,
    review_comment VARCHAR(500) NULL,
    reviewed_at DATETIME(3) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_cert_item_tenant_campaign (tenant_id, campaign_id, decision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
