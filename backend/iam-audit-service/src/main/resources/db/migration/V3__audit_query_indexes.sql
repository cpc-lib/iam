-- DEF-088: Composite indexes for cold-archive cutoff tenant discovery and resource-type OLAP aggregation.
CREATE INDEX idx_audit_created_tenant ON iam_audit_log (created_at, tenant_id);
CREATE INDEX idx_audit_tenant_resource ON iam_audit_log (tenant_id, resource_type);
