-- Owner: iam-workflow-service / iam_workflow
-- V2: Native Multi-Stage Approval Engine tables (pluggable alternative to Flowable ACT_* engine)

CREATE TABLE iam_wf_native_definition (
    id                 BIGINT UNSIGNED NOT NULL,
    tenant_id          BIGINT UNSIGNED NOT NULL,
    process_def_id     VARCHAR(128) NOT NULL,
    process_def_key    VARCHAR(128) NOT NULL,
    model_name         VARCHAR(128) NOT NULL,
    def_version        INT NOT NULL DEFAULT 1,
    deployment_id      VARCHAR(64) NOT NULL,
    bpmn_xml           MEDIUMTEXT NOT NULL,
    created_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_native_def_id (process_def_id),
    UNIQUE KEY uk_native_def_key_ver (tenant_id, process_def_key, def_version),
    KEY idx_native_def_lookup (tenant_id, process_def_key, def_version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_native_instance (
    id                    BIGINT UNSIGNED NOT NULL,
    tenant_id             BIGINT UNSIGNED NOT NULL,
    process_instance_id   VARCHAR(64) NOT NULL,
    process_def_id        VARCHAR(128) NOT NULL,
    process_def_key       VARCHAR(128) NOT NULL,
    def_version           INT NOT NULL DEFAULT 1,
    business_key          VARCHAR(64) NOT NULL,
    applicant_user_id     BIGINT UNSIGNED NOT NULL,
    status                VARCHAR(32) NOT NULL DEFAULT 'IN_PROGRESS',
    variables_json        MEDIUMTEXT NOT NULL,
    completed_flows_json  TEXT NULL,
    started_at            DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at          DATETIME(3) NULL,
    version               BIGINT UNSIGNED NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_native_inst_pid (process_instance_id),
    KEY idx_native_inst_tenant_bk (tenant_id, business_key),
    CONSTRAINT ck_native_inst_status CHECK (status IN ('IN_PROGRESS', 'RETURNED_FOR_REVISION', 'APPROVED', 'REJECTED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_native_node_instance (
    id                   BIGINT UNSIGNED NOT NULL,
    tenant_id            BIGINT UNSIGNED NOT NULL,
    process_instance_id  VARCHAR(64) NOT NULL,
    activity_id          VARCHAR(128) NOT NULL,
    activity_name        VARCHAR(128) NOT NULL,
    node_type            VARCHAR(32) NOT NULL DEFAULT 'APPROVAL',
    approval_mode        VARCHAR(32) NOT NULL DEFAULT 'OR_SIGN',
    quorum_threshold     INT NOT NULL DEFAULT 1,
    total_tasks          INT NOT NULL DEFAULT 1,
    approved_count       INT NOT NULL DEFAULT 0,
    rejected_count       INT NOT NULL DEFAULT 0,
    next_activity_override VARCHAR(128) NULL,
    status               VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    loop_round           INT NOT NULL DEFAULT 1,
    started_at           DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at         DATETIME(3) NULL,
    version              BIGINT UNSIGNED NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    KEY idx_native_node_pid_status (tenant_id, process_instance_id, status),
    KEY idx_native_node_pid_act (tenant_id, process_instance_id, activity_id, loop_round),
    CONSTRAINT ck_native_node_status CHECK (status IN ('ACTIVE', 'APPROVED', 'REJECTED', 'RETURNED', 'CANCELLED', 'SKIPPED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_native_task (
    id                   BIGINT UNSIGNED NOT NULL,
    tenant_id            BIGINT UNSIGNED NOT NULL,
    task_id              VARCHAR(64) NOT NULL,
    process_instance_id  VARCHAR(64) NOT NULL,
    node_instance_id     BIGINT UNSIGNED NOT NULL,
    activity_id          VARCHAR(128) NOT NULL,
    activity_name        VARCHAR(128) NOT NULL,
    assignee_user_id     VARCHAR(64) NOT NULL,
    owner_user_id        VARCHAR(64) NULL,
    delegation_state     VARCHAR(32) NULL,
    task_kind            VARCHAR(32) NOT NULL DEFAULT 'NORMAL',
    status               VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    comment              VARCHAR(1000) NULL,
    created_at           DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at         DATETIME(3) NULL,
    version              BIGINT UNSIGNED NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_native_task_id (task_id),
    KEY idx_native_task_assignee (tenant_id, assignee_user_id, status, created_at),
    KEY idx_native_task_node (tenant_id, node_instance_id, status),
    KEY idx_native_task_pid (tenant_id, process_instance_id, status),
    CONSTRAINT ck_native_task_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'RETURNED', 'AUTO_CANCELLED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE iam_wf_native_after_queue (
    id                   BIGINT UNSIGNED NOT NULL,
    tenant_id            BIGINT UNSIGNED NOT NULL,
    process_instance_id  VARCHAR(64) NOT NULL,
    source_node_inst_id  BIGINT UNSIGNED NOT NULL,
    seq_no               INT NOT NULL DEFAULT 1,
    injected_activity_id VARCHAR(128) NOT NULL,
    injected_name        VARCHAR(128) NOT NULL,
    assignee_user_id     VARCHAR(64) NOT NULL,
    consumed             TINYINT NOT NULL DEFAULT 0,
    created_at           DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_native_after_queue (tenant_id, process_instance_id, source_node_inst_id, consumed, seq_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
