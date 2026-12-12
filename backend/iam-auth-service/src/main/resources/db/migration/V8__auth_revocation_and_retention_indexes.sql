-- DEF-112: Add revocation hot-path indexes for user/tenant token & session revocation
-- and retention cleanup indexes for iam_login_session and iam_login_delivery.
CREATE INDEX idx_refresh_tenant_user_status ON iam_refresh_token (tenant_id, user_id, status);
CREATE INDEX idx_refresh_tenant_status ON iam_refresh_token (tenant_id, status);
CREATE INDEX idx_session_tenant_status_id ON iam_login_session (tenant_id, status, id);
CREATE INDEX idx_session_status_updated ON iam_login_session (status, updated_at);
CREATE INDEX idx_login_delivery_status_updated ON iam_login_delivery (delivery_status, updated_at);
