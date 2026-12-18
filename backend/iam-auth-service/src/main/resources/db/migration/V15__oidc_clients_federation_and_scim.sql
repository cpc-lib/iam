CREATE TABLE IF NOT EXISTS iam_oidc_client (
    id BIGINT NOT NULL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    client_id VARCHAR(96) NOT NULL,
    client_name VARCHAR(128) NOT NULL,
    client_secret_hash VARCHAR(64) NULL,
    redirect_uris_json VARCHAR(2000) NOT NULL,
    grant_types_json VARCHAR(512) NOT NULL DEFAULT '["authorization_code"]',
    scopes_json VARCHAR(512) NOT NULL DEFAULT '["openid","profile","email"]',
    pkce_required TINYINT(1) NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_oidc_client_tenant_cid (tenant_id, client_id)
);

CREATE TABLE IF NOT EXISTS iam_oidc_auth_code (
    id BIGINT NOT NULL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    client_id VARCHAR(96) NOT NULL,
    user_id BIGINT NOT NULL,
    redirect_uri VARCHAR(512) NOT NULL,
    scope VARCHAR(255) NOT NULL DEFAULT 'openid',
    code_challenge VARCHAR(128) NULL,
    code_challenge_method VARCHAR(16) NULL,
    expires_at TIMESTAMP(3) NOT NULL,
    consumed_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_oidc_code_tenant_hash (tenant_id, code_hash),
    INDEX idx_oidc_code_tenant_expiry (tenant_id, expires_at)
);

CREATE TABLE IF NOT EXISTS iam_identity_provider (
    id BIGINT NOT NULL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    provider_code VARCHAR(64) NOT NULL,
    provider_type VARCHAR(32) NOT NULL,
    display_name VARCHAR(128) NOT NULL,
    issuer_url VARCHAR(512) NULL,
    client_id VARCHAR(128) NULL,
    client_secret_ref VARCHAR(255) NULL,
    metadata_url VARCHAR(512) NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    auto_provision_scim TINYINT(1) NOT NULL DEFAULT 0,
    created_by BIGINT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_idp_tenant_code (tenant_id, provider_code)
);
