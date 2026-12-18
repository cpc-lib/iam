ALTER TABLE iam_job_execution_log
    ADD COLUMN initiator_tenant_id BIGINT NOT NULL DEFAULT 0 AFTER execution_id;
