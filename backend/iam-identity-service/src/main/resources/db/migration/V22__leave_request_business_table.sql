-- Pure business table for Leave Requests (AGENTS.md §3.1: strictly isolated from workflow/approval tables).
-- Workflow/approval metadata (processInstanceId, workflowKey, approver, comment, trace) lives exclusively
-- in the workflow/approval tables and references this table weakly via (business_type='LEAVE_REQUEST', business_key=id).
CREATE TABLE iam_leave_request (
    id                      BIGINT UNSIGNED NOT NULL,
    tenant_id               BIGINT UNSIGNED NOT NULL,
    applicant_user_id       BIGINT UNSIGNED NOT NULL,
    applicant_department_id BIGINT UNSIGNED NULL,
    leave_type              VARCHAR(32) NOT NULL,
    start_date              DATE NOT NULL,
    end_date                DATE NOT NULL,
    working_days            INT NOT NULL,
    reason                  VARCHAR(512) NOT NULL,
    status                  VARCHAR(32) NOT NULL DEFAULT 'PENDING_APPROVAL',
    version                 BIGINT UNSIGNED NOT NULL DEFAULT 1,
    created_at              DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at              DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_leave_tenant_applicant (tenant_id, applicant_user_id, created_at),
    KEY idx_leave_tenant_status (tenant_id, status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
