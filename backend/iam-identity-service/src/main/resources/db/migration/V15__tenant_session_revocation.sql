-- Owner: iam-identity-service / iam_tenant
-- DEF-155: revoking every session of a disabled tenant calls iam-auth-service over HTTP.
-- If that call fails, the tenant is already DISABLED, so a naive "already disabled -> return"
-- guard would permanently skip the revocation and leave live sessions behind.
-- The revocation intent is therefore persisted independently of the tenant status and is
-- retried until it completes.

ALTER TABLE iam_tenant
    ADD COLUMN session_revocation_status VARCHAR(16) NOT NULL DEFAULT 'COMPLETED'
        COMMENT 'PENDING：停用后待吊销全租户会话；COMPLETED：无需吊销或已吊销' AFTER status,
    ADD CONSTRAINT ck_tenant_session_revocation
        CHECK (session_revocation_status IN ('PENDING', 'COMPLETED'));

CREATE INDEX idx_tenant_pending_revocation
    ON iam_tenant (session_revocation_status, status, id);
