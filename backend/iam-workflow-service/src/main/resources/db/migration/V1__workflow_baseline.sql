-- Owner: iam-workflow-service / iam_workflow
-- Custom IAM workflow governance tables (Flowable ACT_* tables are managed separately by Flowable engine)

CREATE TABLE iam_wf_model (
    id                    BIGINT UNSIGNED NOT NULL,
    tenant_id             BIGINT UNSIGNED NOT NULL,
    model_key             VARCHAR(128) NOT NULL,
    model_name            VARCHAR(128) NOT NULL,
    category              VARCHAR(64) NOT NULL DEFAULT 'PERMISSION_APPROVAL',
    description           VARCHAR(512) NULL,
    bpmn_xml              MEDIUMTEXT NOT NULL,
    status                VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    latest_deployment_id  VARCHAR(64) NULL,
    latest_process_def_id VARCHAR(128) NULL,
    latest_version        INT NOT NULL DEFAULT 0,
    version               BIGINT UNSIGNED NOT NULL DEFAULT 1,
    created_at            DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at            DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_model_key (tenant_id, model_key),
    KEY idx_wf_model_status (tenant_id, status, updated_at),
    CONSTRAINT ck_wf_model_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_route_binding (
    id                     BIGINT UNSIGNED NOT NULL,
    tenant_id              BIGINT UNSIGNED NOT NULL,
    route_name             VARCHAR(128) NOT NULL,
    request_type           VARCHAR(32) NOT NULL,
    priority               INT NOT NULL DEFAULT 100,
    match_condition_json   VARCHAR(2000) NULL,
    model_key              VARCHAR(128) NOT NULL,
    process_definition_key VARCHAR(128) NOT NULL,
    status                 VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    version                BIGINT UNSIGNED NOT NULL DEFAULT 1,
    created_at             DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at             DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_wf_route_match (tenant_id, request_type, status, priority),
    CONSTRAINT ck_wf_route_type CHECK (request_type IN ('ROLE_ASSIGN', 'TEAM_ROLE_ASSIGN', 'RESOURCE_SHARE')),
    CONSTRAINT ck_wf_route_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_instance_ext (
    id                    BIGINT UNSIGNED NOT NULL,
    tenant_id             BIGINT UNSIGNED NOT NULL,
    process_instance_id   VARCHAR(64) NOT NULL,
    process_definition_id VARCHAR(128) NOT NULL,
    workflow_key          VARCHAR(128) NOT NULL,
    workflow_version      INT NOT NULL DEFAULT 1,
    business_key          VARCHAR(64) NOT NULL,
    request_type          VARCHAR(32) NOT NULL,
    applicant_user_id     BIGINT UNSIGNED NOT NULL,
    target_id             BIGINT UNSIGNED NOT NULL,
    target_name           VARCHAR(128) NOT NULL,
    justification         VARCHAR(1000) NOT NULL,
    duration_hours        INT NOT NULL DEFAULT 168,
    status                VARCHAR(32) NOT NULL DEFAULT 'IN_PROGRESS',
    started_at            DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at          DATETIME(3) NULL,
    version               BIGINT UNSIGNED NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_inst_pid (tenant_id, process_instance_id),
    UNIQUE KEY uk_wf_inst_bkey (tenant_id, business_key),
    KEY idx_wf_inst_applicant (tenant_id, applicant_user_id, status, started_at),
    CONSTRAINT ck_wf_inst_status CHECK (status IN ('IN_PROGRESS', 'RETURNED_FOR_REVISION', 'APPROVED', 'REJECTED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_cc_record (
    id                  BIGINT UNSIGNED NOT NULL,
    tenant_id           BIGINT UNSIGNED NOT NULL,
    process_instance_id VARCHAR(64) NOT NULL,
    business_key        VARCHAR(64) NOT NULL,
    activity_id         VARCHAR(128) NOT NULL,
    activity_name       VARCHAR(128) NULL,
    cc_user_id          BIGINT UNSIGNED NOT NULL,
    read_status         VARCHAR(16) NOT NULL DEFAULT 'UNREAD',
    read_at             DATETIME(3) NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_wf_cc_user (tenant_id, cc_user_id, read_status, created_at),
    KEY idx_wf_cc_inst (tenant_id, process_instance_id),
    CONSTRAINT ck_wf_cc_read_status CHECK (read_status IN ('UNREAD', 'READ'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_action_log (
    id                  BIGINT UNSIGNED NOT NULL,
    tenant_id           BIGINT UNSIGNED NOT NULL,
    process_instance_id VARCHAR(64) NOT NULL,
    business_key        VARCHAR(64) NOT NULL,
    task_id             VARCHAR(64) NULL,
    activity_id         VARCHAR(128) NULL,
    activity_name       VARCHAR(128) NULL,
    action_type         VARCHAR(32) NOT NULL,
    operator_user_id    BIGINT UNSIGNED NOT NULL,
    target_user_id      BIGINT UNSIGNED NULL,
    comment             VARCHAR(1000) NULL,
    detail_json         VARCHAR(2000) NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_wf_log_inst (tenant_id, process_instance_id, created_at),
    KEY idx_wf_log_bkey (tenant_id, business_key, created_at),
    KEY idx_wf_log_op (tenant_id, operator_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_callback_outbox (
    id                     BIGINT UNSIGNED NOT NULL,
    tenant_id              BIGINT UNSIGNED NOT NULL,
    idempotency_key        VARCHAR(128) NOT NULL,
    process_instance_id    VARCHAR(64) NOT NULL,
    business_key           VARCHAR(64) NOT NULL,
    final_status           VARCHAR(32) NOT NULL,
    final_approver_user_id BIGINT UNSIGNED NULL,
    final_comment          VARCHAR(1000) NULL,
    delivery_status        VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    retry_count            INT NOT NULL DEFAULT 0,
    next_retry_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    last_error             VARCHAR(1000) NULL,
    created_at             DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at             DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_outbox_idem (idempotency_key),
    KEY idx_wf_outbox_pending (delivery_status, next_retry_at),
    CONSTRAINT ck_wf_outbox_status CHECK (delivery_status IN ('PENDING', 'SENT', 'DEAD_LETTER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
