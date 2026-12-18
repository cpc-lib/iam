CREATE TABLE IF NOT EXISTS iam_global_person (
    id BIGINT NOT NULL PRIMARY KEY,
    primary_email VARCHAR(128) NULL,
    primary_phone VARCHAR(32) NULL,
    full_name VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_global_person_email (primary_email),
    INDEX idx_global_person_phone (primary_phone)
);

CREATE TABLE IF NOT EXISTS iam_user_tenant_membership (
    id BIGINT NOT NULL PRIMARY KEY,
    person_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    membership_role VARCHAR(32) NOT NULL DEFAULT 'MEMBER',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    is_default TINYINT(1) NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_person_tenant_user (person_id, tenant_id, user_id),
    UNIQUE KEY uk_tenant_user_membership (tenant_id, user_id),
    INDEX idx_membership_person_status (person_id, status)
);

CREATE TABLE IF NOT EXISTS iam_offboarding_handover_task (
    id BIGINT NOT NULL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    departing_user_id BIGINT NOT NULL,
    successor_user_id BIGINT NULL,
    handover_domain VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    notes VARCHAR(500) NULL,
    created_by BIGINT NULL,
    completed_by BIGINT NULL,
    completed_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_handover_tenant_departing (tenant_id, departing_user_id, status)
);
