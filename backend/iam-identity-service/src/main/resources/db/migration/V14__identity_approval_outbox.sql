-- Owner: iam-identity-service / iam_identity
-- 审批命令异步化（SPEC §5.4）：approval submit/cancel/resubmit 改为本地 Outbox 投递，
-- 审批单与事件在同一本地事务落库；新增 SUBMITTING 状态表示"本地已受理、工作流未受理"。
-- 不加 CHECK 约束的列（manual_replay_count / manual_replay_budget）保持跨库一致。

ALTER TABLE iam_permission_approval_request DROP CHECK ck_iam_approval_status;

ALTER TABLE iam_permission_approval_request
    ADD CONSTRAINT ck_iam_approval_status
        CHECK (status IN ('SUBMITTING','PENDING','IN_PROGRESS','RETURNED_FOR_REVISION','APPROVED','REJECTED','CANCELLED','GRANT_BLOCKED_SOD'));

CREATE TABLE sys_outbox_event (
    id                  BIGINT UNSIGNED NOT NULL,
    event_id            BIGINT UNSIGNED NOT NULL,
    tenant_id           BIGINT UNSIGNED NOT NULL,
    aggregate_type      VARCHAR(64) NOT NULL,
    aggregate_id        BIGINT UNSIGNED NOT NULL,
    aggregate_version   BIGINT UNSIGNED NOT NULL,
    event_type          VARCHAR(128) NOT NULL,
    schema_version      INT UNSIGNED NOT NULL,
    exchange_name       VARCHAR(128) NOT NULL,
    routing_key         VARCHAR(128) NOT NULL,
    payload             JSON NOT NULL,
    event_status        VARCHAR(32) NOT NULL,
    retry_count         INT UNSIGNED NOT NULL DEFAULT 0,
    manual_replay_count INT UNSIGNED NOT NULL DEFAULT 0,
    manual_replay_budget INT UNSIGNED NOT NULL DEFAULT 0,
    next_retry_at       DATETIME(3) NULL,
    claim_owner         VARCHAR(128) NULL,
    claim_until         DATETIME(3) NULL,
    last_error_code     VARCHAR(128) NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    published_at        DATETIME(3) NULL,
    version             BIGINT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_outbox_event (event_id),
    KEY idx_outbox_relay (event_status, next_retry_at, id),
    KEY idx_outbox_claim (event_status, claim_until, id),
    KEY idx_outbox_aggregate (
        tenant_id, aggregate_type, aggregate_id, aggregate_version),
    KEY idx_outbox_status_published (event_status, published_at),
    CONSTRAINT ck_outbox_status
        CHECK (event_status IN ('PENDING', 'CLAIMED', 'PUBLISHED', 'DEAD', 'DISCARDED')),
    CONSTRAINT ck_outbox_claim_pair CHECK (
        (event_status = 'CLAIMED' AND claim_owner IS NOT NULL AND claim_until IS NOT NULL)
        OR
        (event_status <> 'CLAIMED' AND claim_owner IS NULL AND claim_until IS NULL)
    ),
    CONSTRAINT ck_outbox_published_at CHECK (
        (event_status = 'PUBLISHED' AND published_at IS NOT NULL)
        OR
        (event_status <> 'PUBLISHED' AND published_at IS NULL)
    ),
    CONSTRAINT ck_outbox_retry_count CHECK (retry_count <= 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
