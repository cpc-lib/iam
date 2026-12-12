-- DEF-088: Composite indexes for high-frequency background scan/purge pollers and DR drill queries.
CREATE INDEX idx_file_scan_poll ON iam_file (status, scan_status, id);
CREATE INDEX idx_file_purge_poll ON iam_file (status, legal_hold, id);
CREATE INDEX idx_file_dr_drill_tenant_time ON iam_file_dr_drill_log (tenant_id, executed_at, id);
