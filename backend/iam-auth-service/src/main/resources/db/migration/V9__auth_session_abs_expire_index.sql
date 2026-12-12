-- Owner: iam-auth-service / iam_auth
-- DEF-118: Composite index supporting bounded cleanup of expired ACTIVE login sessions without full-table scan.

ALTER TABLE iam_login_session
    ADD INDEX idx_session_status_abs_expire (status, absolute_expire_at);
