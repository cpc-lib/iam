-- Owner: iam-audit-service / iam_audit
-- MySQL 8.4 LTS; connection timezone MUST be UTC.
-- Tamper-evident per-tenant SHA-256 hash chain (spec §14.2.7) plus per-tenant
-- retention policies. Rows written before this migration keep NULL digests and
-- are reported as broken by chain verification (Fail-Closed).

ALTER TABLE iam_audit_log
    ADD COLUMN prev_digest CHAR(64) NULL AFTER trace_id,
    ADD COLUMN digest CHAR(64) NULL AFTER prev_digest;

CREATE TABLE iam_audit_chain_anchor (
    tenant_id    BIGINT UNSIGNED NOT NULL,
    last_digest  CHAR(64) NOT NULL,
    last_log_id  BIGINT UNSIGNED NOT NULL,
    version      BIGINT UNSIGNED NOT NULL DEFAULT 0,
    updated_at   DATETIME(3) NOT NULL,
    PRIMARY KEY (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_audit_retention_policy (
    tenant_id      BIGINT UNSIGNED NOT NULL,
    retention_days INT NOT NULL,
    updated_by     BIGINT UNSIGNED NULL,
    updated_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    version        BIGINT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id),
    CONSTRAINT ck_audit_retention_days CHECK (retention_days BETWEEN 1 AND 3650)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
