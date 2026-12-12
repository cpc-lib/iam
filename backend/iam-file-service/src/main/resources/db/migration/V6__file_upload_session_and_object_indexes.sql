-- DEF-110: Add indexes for quota reserved-byte aggregation, terminal upload session retention cleanup,
-- and shared content-addressed object reference checks during physical purge.
CREATE INDEX idx_upload_tenant_status ON iam_file_upload_session (tenant_id, status);
CREATE INDEX idx_upload_status_updated ON iam_file_upload_session (status, updated_at);
CREATE INDEX idx_file_object_status ON iam_file (object_id, status);
