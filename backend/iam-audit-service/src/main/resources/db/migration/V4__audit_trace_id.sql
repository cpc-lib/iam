-- SPEC §14.1: every audit record must carry the end-to-end TraceId so that a
-- security event can be correlated with gateway/service logs. Nullable because
-- events consumed from MQ may arrive without an inbound trace context.
ALTER TABLE iam_audit_log
    ADD COLUMN trace_id VARCHAR(64) NULL AFTER detail;
