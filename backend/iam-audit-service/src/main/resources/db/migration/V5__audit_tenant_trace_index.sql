-- Support trace-scoped audit inquiries on the admin read model: equality filter on
-- trace_id within a tenant, keeping created_at in the index for the default ORDER BY.
CREATE INDEX idx_audit_tenant_trace ON iam_audit_log (tenant_id, trace_id, created_at);
