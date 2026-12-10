-- DEF-008: Native approval engine task SLA deadline and timeout policy tracking
ALTER TABLE iam_wf_native_task ADD COLUMN due_at DATETIME(3) NULL;
ALTER TABLE iam_wf_native_task ADD COLUMN timeout_action VARCHAR(32) NULL;
CREATE INDEX idx_native_task_due ON iam_wf_native_task (status, due_at);
