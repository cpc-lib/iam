-- DEF-105: Add retention index on iam_wf_callback_outbox for bounded SENT cleanup
-- and composite index on iam_wf_instance_ext to avoid filesort on tenant listing.
CREATE INDEX idx_wf_outbox_status_updated ON iam_wf_callback_outbox (delivery_status, updated_at);
CREATE INDEX idx_wf_inst_tenant_status_started ON iam_wf_instance_ext (tenant_id, status, started_at);
