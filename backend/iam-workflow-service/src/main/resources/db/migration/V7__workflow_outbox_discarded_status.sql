-- DEF-171: allow terminal DISCARDED status for workflow callback outbox dead letters so
-- operators can abandon unrecoverable events without deleting rows (audit preserved).
ALTER TABLE iam_wf_callback_outbox DROP CHECK ck_wf_outbox_status;
ALTER TABLE iam_wf_callback_outbox
    ADD CONSTRAINT ck_wf_outbox_status
    CHECK (delivery_status IN ('PENDING', 'SENT', 'DEAD_LETTER', 'DISCARDED'));
