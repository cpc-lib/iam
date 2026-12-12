-- DEF-100: Add standalone created_at index for bounded job execution log retention cleanup.
CREATE INDEX idx_iam_job_exec_created ON iam_job_execution_log (created_at);
