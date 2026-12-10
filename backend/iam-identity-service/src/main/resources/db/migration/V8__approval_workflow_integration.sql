-- Owner: iam-identity-service / iam_identity
-- Integrate permission approval requests with Flowable iam-workflow-service

ALTER TABLE iam_permission_approval_request
    ADD COLUMN process_instance_id VARCHAR(64) NULL AFTER status,
    ADD COLUMN workflow_key VARCHAR(128) NULL AFTER process_instance_id,
    ADD COLUMN workflow_version INT NULL AFTER workflow_key;

ALTER TABLE iam_permission_approval_request
    DROP CHECK ck_iam_approval_status;

ALTER TABLE iam_permission_approval_request
    ADD CONSTRAINT ck_iam_approval_status
        CHECK (status IN ('PENDING', 'IN_PROGRESS', 'RETURNED_FOR_REVISION', 'APPROVED', 'REJECTED', 'CANCELLED', 'GRANT_BLOCKED_SOD'));

ALTER TABLE iam_permission_approval_request
    ADD UNIQUE KEY uk_approval_process_instance (tenant_id, process_instance_id);
