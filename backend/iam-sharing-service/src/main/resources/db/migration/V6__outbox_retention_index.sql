-- DEF-100: Add (event_status, published_at) index for bounded PUBLISHED outbox retention purge.
CREATE INDEX idx_outbox_status_published ON sys_outbox_event (event_status, published_at);
