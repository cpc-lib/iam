-- DEF-100: Add standalone expires_at index for bounded WebAuthn challenge cleanup
-- and (event_status, published_at) index for bounded PUBLISHED outbox retention purge.
CREATE INDEX idx_iam_webauthn_chl_expires ON iam_webauthn_challenge (expires_at);
CREATE INDEX idx_outbox_status_published ON sys_outbox_event (event_status, published_at);
