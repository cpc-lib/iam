-- DEF-100: Add missing idx_outbox_claim index (matching auth/sharing) for SKIP LOCKED relay
-- and (event_status, published_at) index for bounded PUBLISHED outbox retention purge.
CREATE INDEX idx_outbox_claim ON sys_outbox_event (event_status, claim_until, id);
CREATE INDEX idx_outbox_status_published ON sys_outbox_event (event_status, published_at);
